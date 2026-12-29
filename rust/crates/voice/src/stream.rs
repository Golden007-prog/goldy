use crate::{RATE, pcm::power, wipe};

pub const FRAME: usize = 1600;
pub const COOLDOWN_MS: u64 = 420;
const HISTORY: usize = 6;
const LIMIT: usize = 130;

/// Coordinator flags during this entire read. Split a block at any change.
/// Muted includes a manual capture and the hard mute interval after a chime.
#[derive(Clone, Copy, Default, Debug)]
pub struct CaptureState {
    pub playing: bool,
    pub cooling: bool,
    pub muted: bool,
    pub relaxed: bool,
    pub in_turn: bool,
    pub wake_first: bool,
    pub paired: bool,
}

impl CaptureState {
    pub fn after_playback(mut self, now_ms: u64, end_ms: u64) -> Self {
        self.cooling |= now_ms.saturating_sub(end_ms) < COOLDOWN_MS;
        self
    }
}

/// Unverified local data. Dropping a clip clears its private PCM.
pub struct Clip {
    pub pcm: Vec<i16>,
    pub onset_ms: u64,
    pub stop_only: bool,
    pub early_wake: bool,
    pub silent_frames: usize,
}

impl Drop for Clip {
    fn drop(&mut self) {
        wipe(&mut self.pcm);
    }
}

/// Circular 13-second capture. Idle operation reuses the same slots. Partial reads
/// never advance the onset counter, noise estimate or end-of-speech timer.
pub struct SpeechSegmenter {
    ring: Vec<i16>,
    next: usize,
    size: usize,
    offset: usize,
    level: f64,
    last_speech: u64,
    frame_start: u64,
    playback: bool,
    stop_only: bool,
    speaking: bool,
    consecutive: usize,
    voiced: usize,
    quiet: usize,
    pause: usize,
    floor: f64,
    stable: usize,
    average: f64,
    continuation: bool,
    continuation_quiet: usize,
    early_pause: Option<usize>,
}

impl Default for SpeechSegmenter {
    fn default() -> Self {
        Self {
            ring: vec![0; LIMIT * FRAME],
            next: 0,
            size: 0,
            offset: 0,
            level: 0.0,
            last_speech: 0,
            frame_start: 0,
            playback: false,
            stop_only: false,
            speaking: false,
            consecutive: 0,
            voiced: 0,
            quiet: 0,
            pause: 6,
            floor: 120.0,
            stable: 0,
            average: 0.0,
            continuation: false,
            continuation_quiet: 0,
            early_pause: None,
        }
    }
}

impl Drop for SpeechSegmenter {
    fn drop(&mut self) {
        wipe(&mut self.ring);
    }
}

impl SpeechSegmenter {
    pub fn level(&self) -> f64 {
        self.level
    }
    pub fn last_speech_ms(&self) -> u64 {
        self.last_speech
    }
    pub fn remaining(&self) -> usize {
        FRAME - self.offset
    }

    /// A new turn must never inherit even quiet samples from a previous
    /// authorization context. A cut-off utterance remains stop-only until
    /// a full silence interval separates it from a new request.
    pub fn change_context(&mut self) {
        let start = self.next * FRAME;
        let partial_speech = self.offset > 0
            && power(&self.ring[start..start + self.offset]) > 105.0 * 105.0 * self.offset as f64;
        let continuing =
            self.continuation || self.speaking || self.consecutive > 0 || partial_speech;
        self.reset();
        self.last_speech = 0;
        self.continuation = continuing;
    }

    /// Clear pre-roll and any partial frame when microphone ownership changes.
    pub fn reset(&mut self) {
        let start = self.next * FRAME;
        wipe(&mut self.ring[start..start + self.offset]);
        self.offset = 0;
        self.level = 0.0;
        self.playback = false;
        self.stable = 0;
        self.continuation = false;
        self.continuation_quiet = 0;
        self.clear();
    }

    fn purge(&mut self, keep: usize) {
        while self.size > keep {
            let start = (self.next + LIMIT - self.size) % LIMIT * FRAME;
            wipe(&mut self.ring[start..start + FRAME]);
            self.size -= 1;
        }
    }

    fn clear(&mut self) {
        self.purge(0);
        self.stop_only = false;
        self.speaking = false;
        self.consecutive = 0;
        self.voiced = 0;
        self.quiet = 0;
        self.early_pause = None;
    }

    fn snapshot(&self) -> Vec<i16> {
        let start = (self.next + LIMIT - self.size) % LIMIT * FRAME;
        let count = self.size * FRAME;
        let first = count.min(self.ring.len() - start);
        let mut clip = Vec::with_capacity(count);
        clip.extend_from_slice(&self.ring[start..start + first]);
        clip.extend_from_slice(&self.ring[..count - first]);
        clip
    }

    fn stable_noise(&mut self) -> bool {
        let x = self.level;
        if !(80.0..=1100.0).contains(&x) {
            self.stable = 0;
            return false;
        }
        if self.stable == 0 || x < self.average * 0.88 || x > self.average * 1.12 {
            self.stable = 1;
            self.average = x;
        } else {
            self.stable = (self.stable + 1).min(7);
            self.average += (x - self.average) / self.stable as f64;
        }
        if self.stable < 6 {
            return false;
        }
        self.floor = self.average.clamp(65.0, 1050.0);
        true
    }

    /// The matcher receives the complete tentative span locally. It cannot grant
    /// command or upload permission. A negative check never truncates a request.
    pub fn push(
        &mut self,
        samples: &[i16],
        start_ms: u64,
        state: CaptureState,
        early_match: &mut impl FnMut(&[i16]) -> bool,
    ) -> Vec<Clip> {
        let mut clips = Vec::new();
        let mut pos = 0;
        loop {
            if state.muted || (state.cooling && !state.playing && !self.stop_only && !self.playback)
            {
                self.reset();
                break;
            }
            if pos == samples.len() {
                break;
            }
            if self.offset == 0 {
                self.frame_start = start_ms.saturating_add((pos / (RATE / 1000)) as u64);
            }
            self.playback |= state.playing;
            let n = self.remaining().min(samples.len() - pos);
            let begin = self.next * FRAME + self.offset;
            self.ring[begin..begin + n].copy_from_slice(&samples[pos..pos + n]);
            pos += n;
            self.offset += n;
            if self.offset == FRAME {
                self.offset = 0;
                if let Some(clip) = self.frame(state, early_match) {
                    clips.push(clip);
                }
            }
        }
        clips
    }

    fn commit(&mut self, keep: usize) {
        self.next = (self.next + 1) % LIMIT;
        self.size += 1;
        self.purge(keep);
    }

    fn frame(
        &mut self,
        state: CaptureState,
        check: &mut impl FnMut(&[i16]) -> bool,
    ) -> Option<Clip> {
        let playback = std::mem::take(&mut self.playback);
        let start = self.next * FRAME;
        self.level = (power(&self.ring[start..start + FRAME]) / FRAME as f64).sqrt();
        if playback && !self.speaking && !self.stop_only {
            self.purge(0);
        }
        if playback && self.speaking {
            self.stop_only = true;
        }
        if self.stable_noise() && self.speaking && self.voiced < 6 && self.quiet == 0 {
            self.clear();
        }
        let floor = self.floor.clamp(55.0, 1050.0);
        let threshold = if self.speaking {
            (floor * 1.32).max(105.0)
        } else {
            (floor * 1.85).max(145.0)
        };
        let speech = self.level > threshold;
        if self.continuation {
            self.continuation_quiet = if speech {
                0
            } else {
                self.continuation_quiet + 1
            };
            if self.continuation_quiet >= HISTORY {
                self.continuation = false;
            }
        }
        if !self.speaking {
            self.commit(HISTORY);
            if !speech {
                let weight = if self.level < self.floor * 0.6 {
                    0.24
                } else {
                    0.06
                };
                self.floor = (self.floor + (self.level - self.floor) * weight).clamp(65.0, 1050.0);
                self.consecutive = 0;
                self.stop_only = false;
                return None;
            }
            if self.consecutive == 0 {
                self.last_speech = self.frame_start;
            }
            self.consecutive += 1;
            self.stop_only |= playback || self.continuation;
            if self.consecutive >= 2 || self.level > threshold * 1.4 {
                self.speaking = true;
                self.voiced = self.consecutive;
                self.pause = if state.relaxed {
                    11
                } else if state.in_turn {
                    8
                } else {
                    6
                };
                let private = state.wake_first && !state.in_turn;
                self.early_pause = (state.paired && (self.pause == 6 || private))
                    .then_some(if private && self.pause == 6 { 2 } else { 4 });
            }
            return None;
        }
        self.commit(LIMIT);
        if speech {
            self.voiced += 1;
            self.quiet = 0;
        } else {
            self.quiet += 1;
        }
        if self.early_pause == Some(self.quiet)
            && (3..=25).contains(&self.voiced)
            && !self.stop_only
            && !self.continuation
            && self.size < LIMIT
        {
            self.early_pause = None;
            let candidate = Clip {
                pcm: self.snapshot(),
                onset_ms: self.last_speech,
                stop_only: false,
                early_wake: true,
                silent_frames: self.quiet,
            };
            if check(&candidate.pcm) {
                self.clear();
                return Some(candidate);
            }
        }
        let end = if self.voiced >= 6 && !self.stop_only {
            self.pause.max(9)
        } else {
            self.pause
        };
        if self.quiet < end && self.size < LIMIT {
            return None;
        }
        if self.quiet < end {
            self.continuation = true;
            self.continuation_quiet = self.quiet;
        }
        let clip = (self.voiced >= 2).then(|| Clip {
            pcm: self.snapshot(),
            onset_ms: self.last_speech,
            stop_only: self.stop_only || self.quiet < end,
            early_wake: false,
            silent_frames: self.quiet,
        });
        self.clear();
        clip
    }
}
