//! Local handling of segmented background audio. The host must bind each clip
//! to the original owner, generation and turn at speech onset. This module
//! deliberately cannot mint an upload receipt or perform any device action.
use crate::{
    Clip, Embedding, Verdict, VoiceProfile, WakeTemplate, verify_command, verify_stop, verify_wake,
};
use std::collections::VecDeque;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum LocalDecision {
    Ignore,
    Pause,
    Acknowledge,
    /// Requires a fresh full command check by the owner-bound session.
    VerifyCommand,
}

/// Keep the separate wake and stop templates local. Load from one account only.
pub struct Phrases<'a> {
    pub wake: Option<&'a WakeTemplate>,
    pub stop: Option<&'a WakeTemplate>,
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub enum Turn {
    /// Lock the waiting state to local-only recognition by default.
    #[default]
    WakeFirst,
    Standard,
    FollowUp,
    Dictation,
    Camera,
    Call,
}

impl Phrases<'_> {
    /// For SpeechSegmenter's early local check. This itself never authorizes a turn.
    pub fn isolated(&self, pcm: &[i16]) -> bool {
        pcm.len() <= 80_000
            && [self.wake, self.stop]
                .into_iter()
                .flatten()
                .any(|template| template.is_paired() && template.matches(pcm))
    }

    /// The caller must still verify age, cancellation and the original turn when
    /// consuming a result. Never retry a failed local phrase as a command.
    pub fn classify(
        &self,
        clip: &Clip,
        turn: Turn,
        profile: &VoiceProfile,
        infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
        mut current: impl FnMut() -> bool,
    ) -> LocalDecision {
        use LocalDecision::*;
        if !current() || !profile.valid() {
            return Ignore;
        }
        let pcm = &clip.pcm;
        let short = pcm.len() <= 80_000;
        let mut checked = |x: &[f32]| if current() { infer(x) } else { None };
        if short && self.stop.is_some_and(|t| t.is_paired() && t.matches(pcm)) {
            return if verify_stop(profile, pcm, &mut checked) && current() {
                Pause
            } else {
                Ignore
            };
        }
        if clip.stop_only {
            return Ignore;
        }
        if short
            && !matches!(turn, Turn::Camera | Turn::Dictation | Turn::Call)
            && let Some(wake) = self.wake.filter(|t| t.matches(pcm))
        {
            let accepted = if wake.is_paired() {
                verify_wake(profile, pcm, &mut checked)
            } else {
                verify_command(profile, pcm, true, &mut checked) == Verdict::CommandMatch
            };
            return if accepted && current() {
                Acknowledge
            } else {
                Ignore
            };
        }
        if clip.early_wake || turn == Turn::WakeFirst || !current() {
            Ignore
        } else {
            VerifyCommand
        }
    }
}

/// Bounded FIFO for the serialized inference worker. The caller retains the
/// original context alongside each clip. Stops have priority on overload.
pub struct Waiting<T> {
    pub clip: Clip,
    pub context: T,
    pub ended_ms: u64,
}

pub struct Backlog<T>(VecDeque<Waiting<T>>);

impl<T> Default for Backlog<T> {
    fn default() -> Self {
        Self(VecDeque::with_capacity(2))
    }
}

impl<T> Backlog<T> {
    pub fn clear(&mut self) {
        self.0.clear();
    }

    fn expire(&mut self, now_ms: u64) {
        self.0.retain(|c| {
            now_ms
                .checked_sub(c.ended_ms)
                .is_some_and(|age| age <= 3500)
        });
    }

    pub fn push(&mut self, capture: Waiting<T>) {
        self.expire(capture.ended_ms);
        if self.0.len() == 2 {
            if let Some(index) = self.0.iter().position(|old| !old.clip.stop_only) {
                self.0.remove(index);
            } else if capture.clip.stop_only {
                self.0.pop_front();
            } else {
                return;
            }
        }
        self.0.push_back(capture);
    }

    pub fn pop(&mut self, now_ms: u64) -> Option<Waiting<T>> {
        self.expire(now_ms);
        self.0.pop_front()
    }
}
