//! Verification and consumption are separate operations. A caller must re-supply
//! actual live state before sending bytes and again before acting on a reply.
use crate::{Goldy, Response, assistant, voice};
use std::collections::VecDeque;
use std::hash::{BuildHasher, RandomState};
use std::sync::Arc;
use std::time::{Duration, Instant};
use voice::policy::{LocalDecision, Phrases, Turn as Mode};

#[derive(Clone, PartialEq, Eq)]
pub struct Context {
    pub account: String,
    pub generation: u64,
    pub profile_revision: u64,
    pub content_revision: u64,
    pub mic_granted: bool,
    pub enrolled: bool,
    pub owner_lock: bool,
    pub consent: bool,
    pub interrupted: bool,
    pub private_mode: bool,
    pub manual: bool,
    pub call: bool,
    pub playing: bool,
    pub cooling: bool,
    pub dictating: bool,
    pub camera: bool,
}

impl Context {
    fn clear(&self) -> bool {
        !self.account.is_empty()
            && self.mic_granted
            && self.enrolled
            && self.owner_lock
            && self.consent
            && !self.interrupted
            && !self.call
            && !self.playing
            && !self.cooling
            && !self.dictating
            && !self.camera
    }
}

#[derive(Default)]
pub(crate) struct Turn {
    wake: Option<(Context, Instant)>,
    pending: Option<(Arc<()>, Context, Instant)>,
    hashes: RandomState,
    seen: VecDeque<(Instant, u64)>,
}

impl Turn {
    pub fn cancel(&mut self) {
        self.pending = None;
        self.wake = None;
    }
}

/// A per-attempt capability. A receipt can never match a different session,
/// even if account, clock, generation and transcript are identical.
pub struct Receipt(Arc<()>);

pub struct Capture<'a> {
    pub clip: &'a voice::Clip,
    pub onset: Instant,
    pub finished: Instant,
    pub snapshot: &'a Context,
}

pub enum Decision {
    Drop,
    Acknowledge,
    Pause,
    Transcribe(Receipt),
}

impl Goldy {
    /// The entire capture is borrowed. The host owns the one permitted transcription call
    /// and must return the single-use receipt with its final result.
    pub fn evaluate(
        &mut self,
        capture: Capture<'_>,
        phrases: &Phrases<'_>,
        profile: &voice::VoiceProfile,
        live: impl Fn() -> Context,
        infer: &mut impl FnMut(&[f32]) -> Option<voice::Embedding>,
    ) -> Decision {
        let Capture {
            clip,
            onset,
            finished,
            snapshot,
        } = capture;
        let woke = self.voice.wake.as_ref().is_some_and(|(turn, start)| {
            turn == snapshot
                && onset
                    .checked_duration_since(*start)
                    .is_some_and(|elapsed| elapsed < Duration::from_secs(10))
        });
        self.voice.cancel();
        let allowed = || {
            snapshot == &live()
                && Instant::now()
                    .checked_duration_since(finished)
                    .is_some_and(|age| age <= Duration::from_millis(3500))
        };
        if self.owner() != snapshot.account
            || !snapshot.clear()
            || onset > finished
            || finished.duration_since(onset) > Duration::from_secs(65)
            || !allowed()
        {
            return Decision::Drop;
        }
        let turn = if woke || snapshot.manual {
            Mode::FollowUp
        } else if snapshot.private_mode {
            Mode::WakeFirst
        } else {
            Mode::Standard
        };
        match phrases.classify(clip, turn, profile, infer, allowed) {
            LocalDecision::Ignore => return Decision::Drop,
            LocalDecision::Pause => {
                self.stop();
                return Decision::Pause;
            }
            LocalDecision::Acknowledge => {
                if !allowed() {
                    return Decision::Drop;
                }
                self.voice.wake = Some((snapshot.clone(), Instant::now()));
                return Decision::Acknowledge;
            }
            LocalDecision::VerifyCommand => (),
        }
        if clip.stop_only || clip.early_wake || turn == Mode::WakeFirst {
            return Decision::Drop;
        }
        let verdict = voice::verify_command(profile, &clip.pcm, true, &mut |x| {
            if allowed() { infer(x) } else { None }
        });
        if verdict != voice::Verdict::CommandMatch || !allowed() {
            return Decision::Drop;
        }
        let hash = self.voice.hashes.hash_one(&clip.pcm);
        self.voice
            .seen
            .retain(|(time, _)| time.elapsed() < Duration::from_secs(30));
        if self.voice.seen.iter().any(|(_, digest)| *digest == hash) {
            return Decision::Drop;
        }
        if self.voice.seen.len() >= 32 {
            self.voice.seen.pop_front();
        }
        self.voice.seen.push_back((finished, hash));
        let token = Arc::new(());
        self.voice.pending = Some((Arc::clone(&token), snapshot.clone(), finished));
        Decision::Transcribe(Receipt(token))
    }

    pub fn dispatch_verified(
        &mut self,
        proof: Receipt,
        live: &Context,
        text: &str,
        now_ms: i64,
        offset: i32,
    ) -> Option<Response> {
        if !Arc::ptr_eq(&self.voice.pending.as_ref()?.0, &proof.0) {
            return None;
        }
        let (_, snapshot, ended) = self.voice.pending.take()?;
        if &snapshot != live
            || self.owner() != live.account
            || ended.elapsed() > Duration::from_secs(8)
            || !live.clear()
        {
            return None;
        }
        let session = assistant::Session::verified_voice(self.owner(), now_ms, offset);
        Some(self.process(&session, text))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    fn context() -> Context {
        Context {
            account: "me".into(),
            generation: 1,
            profile_revision: 2,
            content_revision: 3,
            mic_granted: true,
            enrolled: true,
            owner_lock: true,
            consent: true,
            interrupted: false,
            private_mode: true,
            manual: false,
            call: false,
            playing: false,
            cooling: false,
            dictating: false,
            camera: false,
        }
    }
    #[test]
    fn every_transient_context_change_rejects_a_pending_request() {
        let mut session = Goldy::new("me").unwrap();
        let original = context();
        let mut changed = Vec::new();
        macro_rules! change {
            ($field:ident,$value:expr) => {
                changed.push(Context {
                    $field: $value,
                    ..context()
                })
            };
        }
        change!(account, "guest".into());
        change!(generation, 2);
        change!(profile_revision, 4);
        change!(content_revision, 10);
        change!(mic_granted, false);
        change!(enrolled, false);
        change!(interrupted, true);
        change!(private_mode, false);
        change!(playing, true);
        change!(dictating, true);
        change!(camera, true);
        change!(manual, true);
        change!(cooling, true);
        change!(call, true);
        change!(consent, false);
        change!(owner_lock, false);
        for live in changed {
            let token = Arc::new(());
            session.voice.pending = Some((token.clone(), original.clone(), Instant::now()));
            assert!(
                session
                    .dispatch_verified(Receipt(token), &live, "add task tea", 1, 0)
                    .is_none()
            );
            assert!(session.account.assistant.life.tasks.is_empty());
        }
        let token = Arc::new(());
        session.voice.pending = Some((token.clone(), original.clone(), Instant::now()));
        session.stop();
        assert!(
            session
                .dispatch_verified(Receipt(token), &original, "open books", 1, 0)
                .is_none()
        );
    }

    #[test]
    fn foreign_receipt_cannot_act_or_consume_a_valid_pending_turn() {
        let mut first = Goldy::new("me").unwrap();
        let mut second = Goldy::new("other").unwrap();
        let live = Context {
            account: "other".into(),
            ..context()
        };
        let foreign = Arc::new(());
        let legitimate = Arc::new(());
        first.voice.pending = Some((foreign.clone(), context(), Instant::now()));
        second.voice.pending = Some((legitimate.clone(), live.clone(), Instant::now()));
        assert!(
            second
                .dispatch_verified(Receipt(foreign), &live, "Add task tea", 1000, 0)
                .is_none()
        );
        assert!(second.account.assistant.life.tasks.is_empty());
        assert!(
            second
                .dispatch_verified(Receipt(legitimate), &live, "Add task tea", 1000, 0)
                .is_some()
        );
        assert_eq!(second.account.assistant.life.tasks.len(), 1);
        assert!(second.voice.pending.is_none());
    }
}
