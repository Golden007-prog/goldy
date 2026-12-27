//! Platform-independent, bounded state for one private microphone attempt.
use std::{
    sync::{
        Mutex, OnceLock,
        atomic::{AtomicBool, Ordering},
    },
    time::{Duration, Instant},
};

pub const SAMPLE_RATE: usize = 16_000;
pub const FRAME: usize = SAMPLE_RATE / 20;
const MAX_SECONDS: u32 = 15;
pub const DELIVERY_LIMIT: Duration = Duration::from_secs(1);

#[derive(Debug, Copy, Clone, PartialEq, Eq)]
pub enum Failure {
    Duration,
    Busy,
    Permission,
    Interrupted,
    Timeout,
    Unavailable,
}

impl Failure {
    pub fn message(self) -> String {
        let message = match self {
            Self::Duration => "Choose a recording length from 1 to 15 seconds.",
            Self::Busy => "The microphone is busy. Finish the other recording and try again.",
            Self::Permission => "Allow microphone access, then start a new check.",
            Self::Interrupted => {
                "Recording interrupted. Stay in Goldy and pause calls or playback before retrying."
            }
            Self::Timeout => "I didn’t get a complete recording. Start a new check.",
            Self::Unavailable => {
                "I couldn’t open the microphone. Check your audio settings and try again."
            }
        };
        message.to_owned()
    }
}

pub struct WindowState {
    pub finishing: bool,
    pub destroyed: bool,
    pub focused: bool,
    pub picture_in_picture: bool,
    pub multi_window: bool,
    pub interactive: bool,
    pub device_locked: bool,
    pub keyguard_locked: bool,
}
impl WindowState {
    pub fn visible(&self) -> Result<(), Failure> {
        if self.finishing
            || self.destroyed
            || !self.focused
            || self.picture_in_picture
            || self.multi_window
            || !self.interactive
            || self.device_locked
            || self.keyguard_locked
        {
            return Err(Failure::Interrupted);
        }
        Ok(())
    }
}

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Phase {
    Before,
    Recording,
    Delivery,
}

/// A fresh snapshot on each check. Unknown service responses fail in JNI.
pub struct AudioState {
    pub mode: i32,
    pub music: bool,
    pub muted: bool,
    pub active_players: i32,
    pub active_recorders: i32,
}

impl AudioState {
    pub fn verify(&self, phase: Phase) -> Result<(), Failure> {
        if self.mode != 0
            || self.music
            || self.muted
            || self.active_players != 0
            || self.active_recorders < 0
        {
            return Err(Failure::Interrupted);
        }
        // Android's active-source list may briefly retain the just-released
        // input. Once stopped, no more audio can enter this clip.
        if phase != Phase::Delivery && self.active_recorders > i32::from(phase == Phase::Recording)
        {
            return Err(Failure::Busy);
        }
        Ok(())
    }
}

/// Held through AudioRecord.release(), including after UI cancellation.
pub struct Lease(&'static AtomicBool);
impl Lease {
    pub fn claim(flag: &'static AtomicBool) -> Result<Self, Failure> {
        flag.compare_exchange(false, true, Ordering::AcqRel, Ordering::Acquire)
            .map(|_| Self(flag))
            .map_err(|_| Failure::Busy)
    }
}
impl Drop for Lease {
    fn drop(&mut self) {
        self.0.store(false, Ordering::Release);
    }
}

/// No Clone/Debug. A rejected, cancelled, timed-out or unclaimed sample is erased
/// without requiring the foreground UI to come back to collect it.
pub struct Clip(Vec<i16>);
impl Clip {
    pub fn take(mut self) -> Vec<i16> {
        std::mem::take(&mut self.0)
    }
}
impl Drop for Clip {
    fn drop(&mut self) {
        wipe(&mut self.0);
    }
}

pub fn wipe(samples: &mut [i16]) {
    zeroize::Zeroize::zeroize(samples);
}

pub struct Capture {
    clip: Clip,
    count: usize,
    limit: Duration,
    last_progress: Duration,
}
impl Capture {
    pub fn new(seconds: u32) -> Result<Self, Failure> {
        if !(1..=MAX_SECONDS).contains(&seconds) {
            return Err(Failure::Duration);
        }
        Ok(Self {
            clip: Clip(vec![0; seconds as usize * SAMPLE_RATE]),
            count: 0,
            limit: Duration::from_secs(u64::from(seconds) + 2),
            last_progress: Duration::ZERO,
        })
    }
    pub fn window(&mut self) -> &mut [i16] {
        let end = (self.count + FRAME).min(self.clip.0.len());
        &mut self.clip.0[self.count..end]
    }
    pub fn commit(&mut self, count: usize, elapsed: Duration) -> Result<bool, Failure> {
        if count > self.window().len() || elapsed < self.last_progress {
            return Err(Failure::Interrupted);
        }
        if elapsed > self.limit || elapsed - self.last_progress > Duration::from_millis(850) {
            return Err(Failure::Timeout);
        }
        if count > 0 {
            self.count += count;
            self.last_progress = elapsed;
        }
        Ok(self.count == self.clip.0.len())
    }
    pub fn finish(self) -> Result<Clip, Failure> {
        if self.count != self.clip.0.len() {
            return Err(Failure::Interrupted);
        }
        Ok(self.clip)
    }
}

pub type Outcome = Result<Clip, Failure>;

/// Each attempt has its own slot. Stopping cannot leave a late result for a
/// different attempt, and no audio is placed in a general event queue.
#[derive(Default)]
pub struct Ticket {
    cancelled: AtomicBool,
    started: OnceLock<Instant>,
    result: Mutex<Option<(Instant, Outcome)>>,
}

impl Ticket {
    /// Only the worker may publish a start, after the recorder is running.
    pub fn mark_started(&self, start: Instant) -> Result<(), Failure> {
        self.current()?;
        self.started.set(start).map_err(|_| Failure::Interrupted)?;
        self.current()
    }

    pub fn started_at(&self) -> Option<Instant> {
        self.current().ok()?;
        self.started.get().copied()
    }

    pub fn current(&self) -> Result<(), Failure> {
        if self.cancelled.load(Ordering::Acquire) {
            Err(Failure::Interrupted)
        } else {
            Ok(())
        }
    }
    pub fn cancel(&self) {
        self.cancelled.store(true, Ordering::Release);
        if let Ok(mut slot) = self.result.lock() {
            *slot = None;
        }
    }
    pub fn publish(&self, now: Instant, result: Outcome) -> bool {
        let Ok(mut slot) = self.result.lock() else {
            return false;
        };
        if self.current().is_err() || slot.is_some() {
            return false;
        }
        *slot = Some((now, result));
        true
    }
    pub fn take(&self, now: Instant) -> Option<Outcome> {
        let (when, result) = self.result.lock().ok()?.take()?;
        if self.cancelled.swap(true, Ordering::AcqRel)
            || now
                .checked_duration_since(when)
                .is_none_or(|age| age > DELIVERY_LIMIT)
        {
            Some(Err(Failure::Interrupted))
        } else {
            Some(result)
        }
    }
    pub fn expire(&self) {
        if let Ok(mut slot) = self.result.lock()
            && let Some((_, value)) = slot.as_mut()
            && value.is_ok()
        {
            *value = Err(Failure::Interrupted);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn foreground() -> WindowState {
        WindowState {
            finishing: false,
            destroyed: false,
            focused: true,
            picture_in_picture: false,
            multi_window: false,
            interactive: true,
            device_locked: false,
            keyguard_locked: false,
        }
    }
    fn quiet() -> AudioState {
        AudioState {
            mode: 0,
            music: false,
            muted: false,
            active_players: 0,
            active_recorders: 0,
        }
    }

    #[test]
    fn losing_any_window_condition_vetoes_delivery() {
        assert!(foreground().visible().is_ok());
        for state in [
            WindowState {
                finishing: true,
                ..foreground()
            },
            WindowState {
                destroyed: true,
                ..foreground()
            },
            WindowState {
                focused: false,
                ..foreground()
            },
            WindowState {
                picture_in_picture: true,
                ..foreground()
            },
            WindowState {
                multi_window: true,
                ..foreground()
            },
            WindowState {
                interactive: false,
                ..foreground()
            },
            WindowState {
                device_locked: true,
                ..foreground()
            },
            WindowState {
                keyguard_locked: true,
                ..foreground()
            },
        ] {
            assert_eq!(state.visible(), Err(Failure::Interrupted));
        }
    }

    #[test]
    fn calls_ringing_playback_mute_and_unsupported_modes_block_every_phase() {
        for phase in [Phase::Before, Phase::Recording, Phase::Delivery] {
            assert_eq!(quiet().verify(phase), Ok(()));
            for mode in [-2, -1, 1, 2, 3, 4, 5, 6] {
                assert_eq!(
                    AudioState { mode, ..quiet() }.verify(phase),
                    Err(Failure::Interrupted)
                );
            }
            for state in [
                AudioState {
                    music: true,
                    ..quiet()
                },
                AudioState {
                    muted: true,
                    ..quiet()
                },
                AudioState {
                    active_players: 1,
                    ..quiet()
                },
                AudioState {
                    active_recorders: -1,
                    ..quiet()
                },
            ] {
                assert_eq!(state.verify(phase), Err(Failure::Interrupted));
            }
        }
    }

    #[test]
    fn only_our_current_input_is_allowed_while_recording() {
        let one = AudioState {
            active_recorders: 1,
            ..quiet()
        };
        assert_eq!(one.verify(Phase::Before), Err(Failure::Busy));
        assert_eq!(one.verify(Phase::Recording), Ok(()));
        assert_eq!(one.verify(Phase::Delivery), Ok(()));
        assert_eq!(
            AudioState {
                active_recorders: 2,
                ..quiet()
            }
            .verify(Phase::Recording),
            Err(Failure::Busy)
        );
    }

    #[test]
    fn a_second_request_cannot_steal_the_first_lease() {
        static BUSY: AtomicBool = AtomicBool::new(false);
        let lease = Lease::claim(&BUSY).unwrap();
        let attempt = std::thread::spawn(|| Lease::claim(&BUSY).err());
        assert_eq!(attempt.join().unwrap(), Some(Failure::Busy));
        drop(lease);
        assert!(Lease::claim(&BUSY).is_ok());
    }

    #[test]
    fn uneven_reads_preserve_exact_samples_and_never_expose_the_unwritten_tail() {
        let mut capture = Capture::new(1).unwrap();
        let mut pos = 0;
        let mut turns = 0;
        loop {
            let out = capture.window();
            out.fill(-1);
            let take = out.len().min([0, 1, 37, FRAME, 113, 63][turns % 6]);
            for (i, sample) in out[..take].iter_mut().enumerate() {
                *sample = (pos + i) as i16;
            }
            pos += take;
            turns += 1;
            let done = capture
                .commit(
                    take,
                    Duration::from_micros((pos as u64) * 1_000_000 / 16_000),
                )
                .unwrap();
            if done {
                break;
            }
        }
        let mut result = capture.finish().unwrap().take();
        assert_eq!(result.len(), 16_000);
        assert!(result.iter().enumerate().all(|(i, n)| i as i16 == *n));
        wipe(&mut result);
        assert!(result.iter().all(|&value| value == 0));
    }

    #[test]
    fn invalid_lengths_partial_clips_bad_reads_and_stalls_fail_closed() {
        for seconds in [0, MAX_SECONDS + 1, u32::MAX] {
            assert_eq!(Capture::new(seconds).err(), Some(Failure::Duration));
        }
        let mut incomplete = Capture::new(12).unwrap();
        incomplete.commit(FRAME, Duration::from_millis(50)).unwrap();
        assert!(matches!(incomplete.finish(), Err(Failure::Interrupted)));
        assert_eq!(
            Capture::new(1).unwrap().commit(FRAME + 1, Duration::ZERO),
            Err(Failure::Interrupted)
        );
        assert_eq!(
            Capture::new(1)
                .unwrap()
                .commit(0, Duration::from_millis(851)),
            Err(Failure::Timeout)
        );
        let mut slow = Capture::new(1).unwrap();
        for n in 1..=4 {
            assert_eq!(slow.commit(1, Duration::from_millis(n * 750)), Ok(false));
        }
        assert_eq!(
            slow.commit(1, Duration::from_millis(3001)),
            Err(Failure::Timeout)
        );
    }

    #[test]
    fn cancellation_before_during_and_after_publication_never_delivers_audio() {
        let before = Ticket::default();
        before.cancel();
        assert!(!before.publish(Instant::now(), Ok(Clip(vec![1; 32]))));
        let after = Ticket::default();
        assert!(after.publish(Instant::now(), Ok(Clip(vec![2; 32]))));
        after.cancel();
        assert!(after.take(Instant::now()).is_none());
        for _ in 0..32 {
            let ticket = Ticket::default();
            std::thread::scope(|threads| {
                threads.spawn(|| ticket.publish(Instant::now(), Ok(Clip(vec![3; 64]))));
                ticket.cancel();
            });
            assert!(ticket.take(Instant::now()).is_none());
        }
    }

    #[test]
    fn opening_is_not_recording_and_a_late_start_cannot_revive_a_cancelled_attempt() {
        let ticket = Ticket::default();
        let start = Instant::now();
        assert!(ticket.started_at().is_none());
        ticket.mark_started(start).unwrap();
        assert_eq!(ticket.started_at(), Some(start));
        assert_eq!(
            ticket.mark_started(start + Duration::from_secs(1)),
            Err(Failure::Interrupted)
        );
        assert_eq!(ticket.started_at(), Some(start));
        ticket.cancel();
        assert!(ticket.started_at().is_none());

        let cancelled = Ticket::default();
        cancelled.cancel();
        assert_eq!(cancelled.mark_started(start), Err(Failure::Interrupted));
        assert!(cancelled.started_at().is_none());
    }

    #[test]
    fn only_a_fresh_single_delivery_is_permitted() {
        let now = Instant::now();
        let fresh = Ticket::default();
        assert!(fresh.publish(now, Ok(Clip(vec![7]))));
        assert!(!fresh.publish(now, Ok(Clip(vec![99]))));
        assert_eq!(fresh.take(now).unwrap().unwrap().take(), [7]);
        assert!(fresh.take(now).is_none());
        assert!(!fresh.publish(now, Ok(Clip(vec![8]))));
        for age in [Duration::ZERO, DELIVERY_LIMIT + Duration::from_millis(1)] {
            let stale = Ticket::default();
            assert!(stale.publish(now, Ok(Clip(vec![42; 16]))));
            if age.is_zero() {
                stale.expire();
            }
            assert!(matches!(
                stale.take(now + age),
                Some(Err(Failure::Interrupted))
            ));
        }
    }
}
