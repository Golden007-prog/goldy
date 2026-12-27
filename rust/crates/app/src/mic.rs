//! Android NativeActivity's foreground-only, local microphone.
//!
//! The caller must invoke `start` from a user gesture, cancel on loss of UI focus,
//! account/page changes and Stop, and erase the returned samples after the local check.
//! Permission requests cannot start a recorder. No capture resumes automatically.
mod capture;

use android_activity::AndroidApp;
use capture::{
    AudioState, Capture, DELIVERY_LIMIT, FRAME, Lease, Outcome, Phase, SAMPLE_RATE, Ticket,
};
use jni::{
    JNIEnv, JavaVM,
    objects::{JObject, JShortArray, JValue},
};
use std::{
    sync::{
        Arc,
        atomic::{AtomicBool, AtomicU64, Ordering},
        mpsc,
    },
    thread,
    time::{Duration, Instant},
};

const PERMISSION: &str = "android.permission.RECORD_AUDIO";
const RECORD: &str = "android/media/AudioRecord";
const VOICE_RECOGNITION: i32 = 6;
const CHANNEL_IN_MONO: i32 = 16;
const PCM_16BIT: i32 = 2;
const READ_NON_BLOCKING: i32 = 1;
const RECORDING: i32 = 3;
static BUSY: AtomicBool = AtomicBool::new(false);

pub(super) use capture::Failure;
pub(super) type Check<T> = Result<T, Failure>;
impl From<jni::errors::Error> for Failure {
    fn from(_: jni::errors::Error) -> Self {
        Self::Unavailable
    }
}

struct Job {
    ticket: Arc<Ticket>,
    worker: thread::JoinHandle<()>,
}

pub struct Mic {
    app: AndroidApp,
    permission_epoch: Arc<AtomicU64>,
    job: Option<Job>,
}

impl Mic {
    pub fn new(app: AndroidApp) -> Self {
        Self {
            app,
            permission_epoch: Arc::new(AtomicU64::new(0)),
            job: None,
        }
    }

    /// Re-evaluate the default zone and daylight-saving time for this request.
    pub fn device_offset(&self, now_ms: i64) -> Option<i32> {
        attached(&self.app, |env, _| {
            let zone = env
                .call_static_method(
                    "java/util/TimeZone",
                    "getDefault",
                    "()Ljava/util/TimeZone;",
                    &[],
                )?
                .l()?;
            let offset = env
                .call_method(&zone, "getOffset", "(J)I", &[JValue::Long(now_ms)])?
                .i()?;
            if offset % 60_000 != 0 {
                return Err(Failure::Unavailable);
            }
            Ok(offset / 60_000)
        })
        .ok()
    }

    /// Call only from the Allow microphone button. The Android choice is observed
    /// on the next explicit Start, never through an auto-starting callback.
    pub fn request_permission(&self) {
        if self.job.is_some() || self.app.native_window().is_none() {
            return;
        }
        let epoch = self.permission_epoch.clone();
        let id = epoch.fetch_add(1, Ordering::AcqRel).wrapping_add(1);
        let app = self.app.clone();
        self.app.run_on_java_main_thread(Box::new(move || {
            if epoch.load(Ordering::Acquire) != id || app.native_window().is_none() {
                return;
            }
            let _ = attached(&app, |env, activity| {
                visible(env, activity)?;
                if !permitted(env, activity)? && epoch.load(Ordering::Acquire) == id {
                    let name = env.new_string(PERMISSION)?;
                    let permissions = env.new_object_array(1, "java/lang/String", &name)?;
                    env.call_method(
                        activity,
                        "requestPermissions",
                        "([Ljava/lang/String;I)V",
                        &[JValue::Object(permissions.as_ref()), JValue::Int(7241)],
                    )?;
                }
                Ok(())
            });
        }));
    }

    /// A bounded recording, independent of networking, enrollment and command dispatch.
    pub fn start(&mut self, seconds: u32) -> Result<(), String> {
        if self.job.is_some() {
            return Err(Failure::Busy.message());
        }
        if self.app.native_window().is_none() {
            return Err(Failure::Interrupted.message());
        }
        let requested = Instant::now();
        let lease = Lease::claim(&BUSY).map_err(Failure::message)?;
        let capture = Capture::new(seconds).map_err(Failure::message)?;
        if !attached(&self.app, permitted).map_err(Failure::message)? {
            return Err(Failure::Permission.message());
        }
        self.permission_epoch.fetch_add(1, Ordering::AcqRel);
        let app = self.app.clone();
        let wake = app.create_waker();
        let token = Arc::new(Ticket::default());
        let ticket = token.clone();
        let worker = thread::Builder::new()
            .name("goldy-private-mic".into())
            .spawn(move || {
                let result = record(&app, &token, capture, requested);
                // The attempt retains the global lease until *after* release, even
                // if the UI already discarded its job and requested another check.
                drop(lease);
                let finished = Instant::now();
                if token.publish(finished, result) {
                    wake.wake();
                    // Reclaim undelivered samples if the renderer has stopped polling.
                    while token.current().is_ok() {
                        let Some(remaining) = DELIVERY_LIMIT.checked_sub(finished.elapsed()) else {
                            break;
                        };
                        if remaining.is_zero() {
                            break;
                        }
                        thread::park_timeout(remaining);
                    }
                    token.expire();
                }
            })
            .map_err(|_| Failure::Unavailable.message())?;
        self.job = Some(Job { ticket, worker });
        Ok(())
    }

    pub fn started_at(&self) -> Option<Instant> {
        self.job.as_ref()?.ticket.started_at()
    }

    /// Does not wait for the worker. On success the caller owns the only PCM
    /// buffer and must zeroize it immediately after completing local analysis.
    pub fn poll(&mut self) -> Option<Result<Vec<i16>, String>> {
        let job = self.job.as_ref()?;
        let finished = job.worker.is_finished();
        let value = match job.ticket.take(Instant::now()) {
            Some(result) => result,
            None if finished => Err(Failure::Interrupted),
            None => return None,
        };
        self.cancel();
        Some(
            value
                .and_then(|sample| {
                    if self.app.native_window().is_none() {
                        return Err(Failure::Interrupted);
                    }
                    attached(&self.app, |env, activity| {
                        ready(env, activity, Phase::Delivery)
                    })?;
                    Ok(sample.take())
                })
                .map_err(Failure::message),
        )
    }

    /// Never join on the Android event thread. The worker rechecks this ticket
    /// around every nonblocking read and on both sides of foreground validation.
    pub fn cancel(&mut self) {
        self.permission_epoch.fetch_add(1, Ordering::AcqRel);
        if let Some(job) = self.job.take() {
            job.ticket.cancel();
            job.worker.thread().unpark();
        }
    }
}
impl Drop for Mic {
    fn drop(&mut self) {
        self.cancel();
    }
}

fn clear_exception(env: &JNIEnv<'_>) {
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_clear();
    }
}

/// Borrow AndroidApp's global reference without taking ownership or ever
/// deleting it. The only object handed to the callback is a new local reference.
pub(super) fn attached<T>(
    app: &AndroidApp,
    work: impl FnOnce(&mut JNIEnv<'_>, &JObject<'_>) -> Check<T>,
) -> Check<T> {
    // SAFETY: AndroidApp supplies this VM pointer and is live for the whole call.
    let vm = unsafe { JavaVM::from_raw(app.vm_as_ptr().cast()) }?;
    let mut env = vm.attach_current_thread()?;
    if env.exception_check()? {
        return Err(Failure::Unavailable);
    }
    let result = env.with_local_frame(32, |env| {
        let raw = app.activity_as_ptr().cast::<jni::sys::_jobject>();
        if raw.is_null() {
            return Err(Failure::Interrupted);
        }
        // SAFETY: JObject is repr(transparent) over jobject. The activity's global
        // reference is borrowed only during new_local_ref, with app still alive.
        let global = unsafe { &*std::ptr::addr_of!(raw).cast::<JObject<'_>>() };
        let activity = env.new_local_ref(global)?;
        if activity.is_null() {
            return Err(Failure::Interrupted);
        }
        work(env, &activity)
    });
    if env.exception_check()? {
        clear_exception(&env);
        return Err(Failure::Unavailable);
    }
    result
}

fn permitted(env: &mut JNIEnv<'_>, activity: &JObject<'_>) -> Check<bool> {
    let permission = env.new_string(PERMISSION)?;
    Ok(env
        .call_method(
            activity,
            "checkSelfPermission",
            "(Ljava/lang/String;)I",
            &[JValue::Object(permission.as_ref())],
        )?
        .i()?
        == 0)
}

fn service<'a>(env: &mut JNIEnv<'a>, activity: &JObject<'_>, name: &str) -> Check<JObject<'a>> {
    let key = env.new_string(name)?;
    let result = env
        .call_method(
            activity,
            "getSystemService",
            "(Ljava/lang/String;)Ljava/lang/Object;",
            &[JValue::Object(key.as_ref())],
        )?
        .l()?;
    if result.is_null() {
        return Err(Failure::Unavailable);
    }
    Ok(result)
}
fn flag(env: &mut JNIEnv<'_>, object: &JObject<'_>, method: &str) -> Check<bool> {
    Ok(env.call_method(object, method, "()Z", &[])?.z()?)
}
fn number(env: &mut JNIEnv<'_>, object: &JObject<'_>, method: &str) -> Check<i32> {
    Ok(env.call_method(object, method, "()I", &[])?.i()?)
}
fn visible(env: &mut JNIEnv<'_>, activity: &JObject<'_>) -> Check<()> {
    let power = service(env, activity, "power")?;
    let lock = service(env, activity, "keyguard")?;
    capture::WindowState {
        finishing: flag(env, activity, "isFinishing")?,
        destroyed: flag(env, activity, "isDestroyed")?,
        focused: flag(env, activity, "hasWindowFocus")?,
        picture_in_picture: flag(env, activity, "isInPictureInPictureMode")?,
        multi_window: flag(env, activity, "isInMultiWindowMode")?,
        interactive: flag(env, &power, "isInteractive")?,
        device_locked: flag(env, &lock, "isDeviceLocked")?,
        keyguard_locked: flag(env, &lock, "isKeyguardLocked")?,
    }
    .visible()
}
fn ready(env: &mut JNIEnv<'_>, activity: &JObject<'_>, phase: Phase) -> Check<()> {
    visible(env, activity)?;
    if !permitted(env, activity)? {
        return Err(Failure::Permission);
    }
    let audio = service(env, activity, "audio")?;
    // Reject telephony/communication/ringing modes without requesting phone-state access.
    let players = env
        .call_method(
            &audio,
            "getActivePlaybackConfigurations",
            "()Ljava/util/List;",
            &[],
        )?
        .l()?;
    let sources = env
        .call_method(
            &audio,
            "getActiveRecordingConfigurations",
            "()Ljava/util/List;",
            &[],
        )?
        .l()?;
    AudioState {
        mode: number(env, &audio, "getMode")?,
        music: flag(env, &audio, "isMusicActive")?,
        muted: flag(env, &audio, "isMicrophoneMute")?,
        active_players: number(env, &players, "size")?,
        active_recorders: number(env, &sources, "size")?,
    }
    .verify(phase)
}

// Use the JVM UI thread to check the actual Activity while the worker reads.
// A delayed callback can only return eligibility. It cannot touch the recorder.
// Never block android_main waiting for the Java thread during lifecycle changes.
fn foreground(app: &AndroidApp, token: &Arc<Ticket>, phase: Phase) -> Check<()> {
    token.current()?;
    if app.native_window().is_none() {
        return Err(Failure::Interrupted);
    }
    let (send, recv) = mpsc::sync_channel(1);
    let current = token.clone();
    let activity_app = app.clone();
    app.run_on_java_main_thread(Box::new(move || {
        let valid = current
            .current()
            .and_then(|_| attached(&activity_app, |env, activity| ready(env, activity, phase)));
        let _ = send.send(valid);
    }));
    let start = Instant::now();
    while start.elapsed() < Duration::from_millis(140) {
        token.current()?;
        match recv.recv_timeout(Duration::from_millis(10)) {
            Ok(state) => {
                state?;
                return token.current();
            }
            Err(mpsc::RecvTimeoutError::Disconnected) => break,
            Err(mpsc::RecvTimeoutError::Timeout) => (),
        }
    }
    Err(Failure::Interrupted)
}

struct Recorder<'a, 'local> {
    env: &'a mut JNIEnv<'local>,
    recorder: JObject<'local>,
    scratch: JShortArray<'local>,
    started: bool,
    closed: bool,
}
impl<'a, 'local> Recorder<'a, 'local> {
    fn open(env: &'a mut JNIEnv<'local>) -> Check<Self> {
        let rate = JValue::Int(SAMPLE_RATE as i32);
        let channels = JValue::Int(CHANNEL_IN_MONO);
        let encoding = JValue::Int(PCM_16BIT);
        let minimum = env
            .call_static_method(
                RECORD,
                "getMinBufferSize",
                "(III)I",
                &[rate, channels, encoding],
            )?
            .i()?;
        if !(1..=65_536).contains(&minimum) {
            return Err(Failure::Unavailable);
        }
        let capacity = (minimum * 2).max(6_400);
        let scratch = env.new_short_array(FRAME as i32)?;
        let recorder = env.new_object(
            RECORD,
            "(IIIII)V",
            &[
                JValue::Int(VOICE_RECOGNITION),
                rate,
                channels,
                encoding,
                JValue::Int(capacity),
            ],
        )?;
        let rec = Self {
            env,
            recorder,
            scratch,
            started: false,
            closed: false,
        };
        if number(rec.env, &rec.recorder, "getState")? != 1
            || number(rec.env, &rec.recorder, "getSampleRate")? != SAMPLE_RATE as i32
            || number(rec.env, &rec.recorder, "getAudioFormat")? != PCM_16BIT
            || number(rec.env, &rec.recorder, "getChannelCount")? != 1
        {
            return Err(Failure::Unavailable);
        }
        Ok(rec)
    }

    fn start(&mut self) -> Check<()> {
        self.started = true;
        self.env
            .call_method(&self.recorder, "startRecording", "()V", &[])?;
        self.healthy(false)
    }

    fn healthy(&mut self, require_config: bool) -> Check<()> {
        if number(self.env, &self.recorder, "getRecordingState")? != RECORDING {
            return Err(Failure::Interrupted);
        }
        if AndroidApp::sdk_version() >= 29 {
            let config = self
                .env
                .call_method(
                    &self.recorder,
                    "getActiveRecordingConfiguration",
                    "()Landroid/media/AudioRecordingConfiguration;",
                    &[],
                )?
                .l()?;
            let config = self.env.auto_local(config);
            if (require_config && config.is_null())
                || (!config.is_null() && flag(self.env, &config, "isClientSilenced")?)
            {
                return Err(Failure::Busy);
            }
        }
        Ok(())
    }
    fn read(&mut self, output: &mut [i16]) -> Check<usize> {
        let read = self
            .env
            .call_method(
                &self.recorder,
                "read",
                "([SIII)I",
                &[
                    JValue::Object(self.scratch.as_ref()),
                    JValue::Int(0),
                    JValue::Int(output.len() as i32),
                    JValue::Int(READ_NON_BLOCKING),
                ],
            )?
            .i()?;
        if read < 0 || read as usize > output.len() {
            return Err(Failure::Interrupted);
        }
        let count = read as usize;
        if count > 0 {
            self.env
                .get_short_array_region(&self.scratch, 0, &mut output[..count])?;
            self.env
                .set_short_array_region(&self.scratch, 0, &[0; FRAME])?;
        }
        Ok(count)
    }

    // Never abandon release because a read, stop or array operation threw.
    fn close(&mut self) -> Check<()> {
        if self.closed {
            return Ok(());
        }
        self.closed = true;
        clear_exception(self.env);
        let stopped = !self.started
            || self
                .env
                .call_method(&self.recorder, "stop", "()V", &[])
                .is_ok();
        clear_exception(self.env);
        let released = self
            .env
            .call_method(&self.recorder, "release", "()V", &[])
            .is_ok();
        clear_exception(self.env);
        let wiped = self
            .env
            .set_short_array_region(&self.scratch, 0, &[0; FRAME])
            .is_ok();
        clear_exception(self.env);
        if !stopped || !released || !wiped {
            return Err(Failure::Interrupted);
        }
        Ok(())
    }
}

impl Drop for Recorder<'_, '_> {
    fn drop(&mut self) {
        let _ = self.close();
    }
}

fn record(
    app: &AndroidApp,
    ticket: &Arc<Ticket>,
    mut capture: Capture,
    requested: Instant,
) -> Outcome {
    foreground(app, ticket, Phase::Before)?;
    attached(app, |env, _| {
        ticket.current()?;
        let mut recorder = Recorder::open(env)?;
        foreground(app, ticket, Phase::Before)?;
        if requested.elapsed() > Duration::from_millis(1_500) {
            return Err(Failure::Timeout);
        }
        ticket.current()?;
        recorder.start()?;
        let start = Instant::now();
        ticket.mark_started(start)?;
        let mut checked = start;
        loop {
            ticket.current()?;
            if checked.elapsed() >= Duration::from_millis(50) {
                foreground(app, ticket, Phase::Recording)?;
                recorder.healthy(start.elapsed() >= Duration::from_millis(250))?;
                checked = Instant::now();
            }
            let count = recorder.read(capture.window())?;
            ticket.current()?;
            if capture.commit(count, start.elapsed())? {
                break;
            }
            if count == 0 {
                thread::park_timeout(Duration::from_millis(8));
            }
        }
        foreground(app, ticket, Phase::Recording)?;
        recorder.healthy(true)?;
        recorder.close()?;
        ticket.current()?;
        capture.finish()
    })
}
