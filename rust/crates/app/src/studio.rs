//! Optional foreground-only NativeActivity voice coach. No network client, account
//! store, action executor or transcript is available to this component.
use super::{egui, row};
use crate::mic::Mic;
use goldy_core::voice::{self, Calibration, TrialMode, VoiceProfile, WakeTemplate};
use goldy_inference::Encoder;
use std::sync::{
    Arc,
    atomic::{AtomicBool, Ordering},
    mpsc::{self, Receiver},
};
use std::time::{Duration, Instant};
use zeroize::Zeroizing;

const PASSAGE: &str = "I am teaching Goldy how my voice sounds. Every morning I make a little time to read, take a walk, and plan my day. Then I choose one small task and finish it before starting another.";
#[derive(Clone, Copy, PartialEq)]
enum Mode {
    Reading,
    Teach,
    Wake,
    Command,
}
impl Mode {
    fn seconds(self) -> u32 {
        if self == Mode::Reading { 12 } else { 5 }
    }
    fn instruction(self) -> &'static str {
        match self {
            Mode::Reading => PASSAGE,
            Mode::Teach | Mode::Wake => "Hey Goldy",
            Mode::Command => "What time is it?",
        }
    }
}
enum Outcome {
    Reading(Arc<VoiceProfile>),
    First(Calibration),
    Paired(WakeTemplate),
    Feedback(String),
}
struct Worker {
    cancelled: Arc<AtomicBool>,
    result: Receiver<Outcome>,
}
impl Drop for Worker {
    fn drop(&mut self) {
        self.cancelled.store(true, Ordering::Release);
    }
}

pub(super) struct Studio {
    mic: Mic,
    recording: Option<Mode>,
    worker: Option<Worker>,
    profile: Option<Arc<VoiceProfile>>,
    first: Option<Calibration>,
    paired: Option<Arc<WakeTemplate>>,
    feedback: String,
    mode: Mode,
}

impl Studio {
    pub(super) fn new(mic: Mic) -> Self {
        Self {
            mic,
            recording: None,
            worker: None,
            profile: None,
            first: None,
            paired: None,
            feedback: String::new(),
            mode: Mode::Reading,
        }
    }
    #[cfg(all(test, not(target_os = "android")))]
    pub(super) fn microphone_attempts(&self) -> u32 {
        self.mic.attempts
    }
    #[cfg(target_os = "android")]
    pub(super) fn device_offset(&self, now_ms: i64) -> Option<i32> {
        self.mic.device_offset(now_ms)
    }
    fn remaining(&self, mode: Mode, now: Instant) -> Option<u64> {
        let elapsed = now.saturating_duration_since(self.mic.started_at()?);
        Some(u64::from(mode.seconds()).saturating_sub(elapsed.as_secs()))
    }
    pub(super) fn cancel(&mut self) {
        if self.recording.take().is_some() || self.worker.is_some() {
            self.feedback = "Stopped. Start another recording when you’re ready.".into();
        }
        self.worker = None;
        self.mic.cancel();
        self.first = None;
    }
    fn evaluate(&mut self, mode: Mode, raw: Vec<i16>) {
        let (send, result) = mpsc::channel();
        let cancelled = Arc::new(AtomicBool::new(false));
        self.worker = Some(Worker {
            cancelled: cancelled.clone(),
            result,
        });
        let profile = self.profile.clone();
        let phrase = self.paired.clone();
        let mut setup = self.first.take().unwrap_or_default();
        let samples = Zeroizing::new(raw);
        std::thread::spawn(move || {
            let current = || !cancelled.load(Ordering::Acquire);
            if !current() {
                return;
            }
            let Ok(mut model) = Encoder::new() else {
                let _ = send.send(Outcome::Feedback(
                    "The local voice check is unavailable.".into(),
                ));
                return;
            };
            let mut encode = |window: &[f32]| {
                if current() {
                    model.encode(window)
                } else {
                    None
                }
            };
            let answer = match (mode, profile.as_deref()) {
                (Mode::Reading, _) => match voice::enroll(&samples, &mut encode) {
                    Some(value) => Outcome::Reading(Arc::new(value)),
                    None => {
                        Outcome::Feedback("Try the full reading again in a quieter place.".into())
                    }
                },
                (_, None) => Outcome::Feedback("Read the sample first.".into()),
                (Mode::Teach, Some(owner)) => match setup.add(&samples, owner, &mut encode) {
                    Ok(None) => Outcome::First(setup),
                    Ok(Some(pair)) => Outcome::Paired(pair),
                    Err(verdict) => Outcome::Feedback(verdict.message().into()),
                },
                (_, Some(owner)) => {
                    let pair = Zeroizing::new(
                        phrase
                            .as_deref()
                            .map(WakeTemplate::serialize)
                            .unwrap_or_default(),
                    );
                    let trial = if mode == Mode::Wake {
                        TrialMode::Wake(&pair)
                    } else {
                        TrialMode::Command {
                            reject_overlap: true,
                        }
                    };
                    let mut wav = Zeroizing::new(voice::encode_wav(&samples));
                    let verdict =
                        voice::rehearsal_while(&mut wav, trial, Some(owner), &mut encode, current);
                    Outcome::Feedback(verdict.message().into())
                }
            };
            if current() {
                let _ = send.send(answer);
            }
        });
    }
    pub(super) fn tick(&mut self, ctx: &egui::Context) {
        if self.recording.is_none() && self.worker.is_none() {
            return;
        }
        if !ctx.input(|i| i.focused) {
            self.cancel();
            return;
        }
        ctx.request_repaint_after(Duration::from_millis(90));
        if let Some(result) = self.mic.poll() {
            if let Some(mode) = self.recording.take() {
                match result {
                    Ok(pcm) => self.evaluate(mode, pcm),
                    Err(e) => self.feedback = e,
                }
            } else if let Ok(mut pcm) = result {
                pcm.fill(0);
            }
        }
        let Some(worker) = &self.worker else { return };
        match worker.result.try_recv() {
            Ok(answer) => {
                self.feedback = match answer {
                    Outcome::Reading(p) => {
                        self.profile = Some(p);
                        self.paired = None;
                        self.mode = Mode::Command;
                        "Reading ready for this session.".into()
                    }
                    Outcome::First(setup) => {
                        self.first = Some(setup);
                        "Tap Start check and repeat the same phrase.".into()
                    }
                    Outcome::Paired(p) => {
                        self.paired = Some(Arc::new(p));
                        self.mode = Mode::Wake;
                        "Wake phrase ready. Try a check.".into()
                    }
                    Outcome::Feedback(message) => message,
                };
                self.worker = None;
            }
            Err(mpsc::TryRecvError::Disconnected) => {
                self.worker = None;
                self.feedback = "Check interrupted. Try again.".into();
            }
            Err(mpsc::TryRecvError::Empty) => (),
        }
    }
    pub(super) fn ui(&mut self, ui: &mut egui::Ui) {
        ui.label("Private checks only. Recordings stay in memory and are discarded. Your voice match lasts until you close this app or choose Forget.");
        if let Some(mode) = self.recording {
            if let Some(seconds) = self.remaining(mode, Instant::now()) {
                ui.heading(format!("Listening · {seconds} s"));
                ui.label(mode.instruction());
            } else {
                ui.heading("Preparing microphone…");
                ui.label("Wait for Listening before you speak.");
            }
            if row(ui, "Stop and cancel").clicked() {
                self.cancel();
            }
            return;
        }
        if self.worker.is_some() {
            ui.label("Checking on this device…");
            if row(ui, "Stop and cancel").clicked() {
                self.cancel();
            }
            return;
        }
        if !self.feedback.is_empty() {
            ui.label(egui::RichText::new(&self.feedback).strong());
        }
        if self.profile.is_some() {
            ui.horizontal_wrapped(|ui| {
                for (mode, label) in [
                    (Mode::Reading, "Reading"),
                    (Mode::Teach, "Teach wake"),
                    (Mode::Command, "Test voice"),
                    (Mode::Wake, "Test wake"),
                ] {
                    if (mode != Mode::Wake || self.paired.is_some())
                        && ui.selectable_label(self.mode == mode, label).clicked()
                    {
                        if self.mode != mode {
                            self.first = None;
                        }
                        self.mode = mode;
                        self.feedback.clear();
                    }
                }
            });
        }
        if row(ui, "Allow microphone").clicked() {
            self.mic.request_permission();
        }
        let button = if self.mode == Mode::Reading {
            "Record my reading"
        } else {
            "Start check"
        };
        ui.label(format!(
            "Tap {button}, wait for Listening, then say these words once."
        ));
        ui.label(self.mode.instruction());
        if row(ui, button).clicked() {
            match self.mic.start(self.mode.seconds()) {
                Ok(()) => {
                    self.recording = Some(self.mode);
                    self.feedback.clear();
                    ui.ctx().request_repaint();
                }
                Err(message) => self.feedback = message,
            }
        }
        if self.profile.is_some() && row(ui, "Forget this voice match").clicked() {
            self.cancel();
            self.profile = None;
            self.paired = None;
            self.mode = Mode::Reading;
            self.feedback = "Voice match removed.".into()
        }
    }
}
impl Drop for Studio {
    fn drop(&mut self) {
        self.cancel();
    }
}

#[cfg(all(test, not(target_os = "android")))]
mod tests {
    use super::*;
    #[test]
    fn preparation_is_cancellable_and_does_not_shorten_the_prompt() {
        let mut studio = Studio::new(Mic::default());
        studio.recording = Some(Mode::Wake);
        let opened = Instant::now() + Duration::from_millis(1450);
        assert_eq!(studio.remaining(Mode::Wake, opened), None);
        studio.cancel();
        assert!(studio.mic.cancelled);
        assert!(studio.recording.is_none());

        let mut active = Studio::new(Mic::default());
        active.recording = Some(Mode::Wake);
        active.mic.started_at = Some(opened);
        assert_eq!(active.remaining(Mode::Wake, opened), Some(5));
        assert_eq!(
            active.remaining(Mode::Wake, opened + Duration::from_millis(1200)),
            Some(4)
        );
        active.cancel();
        assert_eq!(active.remaining(Mode::Wake, opened), None);
    }

    #[test]
    fn rehearsal_is_explicit_and_cancel_discards_late_work() {
        let mut studio = Studio::new(Mic::default());
        let ctx = egui::Context::default();
        let _ = ctx.run(Default::default(), |ctx| {
            studio.tick(ctx);
            egui::CentralPanel::default().show(ctx, |ui| studio.ui(ui));
        });
        assert_eq!(studio.mic.attempts, 0);
        assert!(studio.mic.start(12).is_err());
        assert!(studio.recording.is_none());
        let (send, result) = mpsc::channel();
        let cancelled = Arc::new(AtomicBool::new(false));
        studio.worker = Some(Worker {
            cancelled: cancelled.clone(),
            result,
        });
        studio.cancel();
        assert!(cancelled.load(Ordering::Acquire));
        assert!(studio.mic.cancelled);
        assert!(send.send(Outcome::Feedback("late".into())).is_err());
        assert!(studio.profile.is_none());
        assert!(studio.first.is_none());
        assert!(studio.paired.is_none());
    }
}
