use crate::{
    Embedding, Scratch, VoiceProfile, WakeTemplate, parse_wav, pcm, speaker, verify_command, wipe,
};

#[derive(Clone, Copy, Debug, PartialEq, Eq, serde::Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Verdict {
    WakeMatch,
    CommandMatch,
    SetUpVoice,
    SetUpWake,
    EnableLock,
    Permission,
    MicBusy,
    Interrupted,
    Unavailable,
    Silent,
    Quiet,
    Clipped,
    Noisy,
    Short,
    Long,
    Split,
    Unclear,
    Start,
    End,
    Phrase,
    Overlap,
    Retry,
}

impl Verdict {
    pub fn message(self) -> &'static str {
        match self {
            Self::WakeMatch => {
                "The phrase matched this time. Wait for the chime before asking your question."
            }
            Self::CommandMatch => "This sample passed the voice check. No command was run.",
            Self::SetUpVoice => "Set up your reading in My voice first.",
            Self::SetUpWake => "Teach “Hey Goldy” in Hands-free first.",
            Self::EnableLock => "Turn on your saved voice match in My voice.",
            Self::Permission => "Allow microphone access to try this check.",
            Self::MicBusy => "The microphone is busy or muted. Try again when it’s free.",
            Self::Interrupted => "Recording interrupted. Try again with this window open.",
            Self::Unavailable => {
                "I couldn’t check the saved voice. Close this check and try again."
            }
            Self::Silent => "I didn’t hear speech. Check that the microphone is clear.",
            Self::Quiet => "That was too quiet. Move a little closer to the phone.",
            Self::Clipped => "The sound was distorted. Hold the phone a little farther away.",
            Self::Noisy => {
                "It’s hard to separate speech from background sound. Try a quieter spot."
            }
            Self::Short => "I heard too little speech. Say the whole phrase once.",
            Self::Long => "I heard extra sound. Say only “Hey Goldy” once.",
            Self::Split => "There was a long gap. Say “Hey Goldy” with a shorter pause.",
            Self::Unclear => "The sound wasn’t clear. Try your usual speaking voice.",
            Self::Start => "I may have missed the start. Wait for Listening before you speak.",
            Self::End => "I may have missed the ending. Pause briefly after the last word.",
            Self::Phrase => "It sounded different from your saved phrase. Try your usual pace.",
            Self::Overlap => {
                "Two voices may have overlapped. Wait until you can speak on your own."
            }
            Self::Retry => "I couldn’t match this sample. Try speaking naturally in a quiet spot.",
        }
    }
}

pub enum TrialMode<'a> {
    Wake(&'a str),
    Command { reject_overlap: bool },
}

impl Default for TrialMode<'_> {
    fn default() -> Self {
        Self::Command {
            reject_overlap: true,
        }
    }
}

/// Manual rehearsal, with no recorder, persistence, network or action interface.
/// The caller retains the original buffer, cleared before any analysis.
pub fn rehearsal(
    wav: &mut [u8],
    mode: TrialMode<'_>,
    profile: Option<&VoiceProfile>,
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> Verdict {
    rehearsal_while(wav, mode, profile, infer, || true)
}

/// Cancel when the visible session, generation, settings or account changes.
pub fn rehearsal_while(
    wav: &mut [u8],
    mode: TrialMode<'_>,
    profile: Option<&VoiceProfile>,
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
    mut current: impl FnMut() -> bool,
) -> Verdict {
    let parsed = if wav.len() <= 288_044 {
        parse_wav(wav).map(Scratch::new)
    } else {
        None
    };
    wipe(wav);
    if !current() {
        return Verdict::Interrupted;
    }
    let Some(profile) = profile.filter(|p| p.valid()) else {
        return Verdict::SetUpVoice;
    };
    let Some(pcm) = parsed else {
        return Verdict::Interrupted;
    };
    let mut checked = |x: &[f32]| if current() { infer(x) } else { None };
    let result = match mode {
        TrialMode::Wake(text) => {
            let Some(template) = WakeTemplate::parse(text).filter(WakeTemplate::is_paired) else {
                return Verdict::SetUpWake;
            };
            match template
                .check(&pcm)
                .and_then(|_| speaker::phrase(profile, &pcm, false, &mut checked))
            {
                Ok(()) => Verdict::WakeMatch,
                Err(reason) => reason,
            }
        }
        TrialMode::Command { reject_overlap } => {
            if pcm.len() < 5120 {
                return Verdict::Short;
            }
            match verify_command(profile, &pcm, reject_overlap, &mut checked) {
                Verdict::Retry => command_hint(&pcm),
                other => other,
            }
        }
    };
    if current() {
        result
    } else {
        Verdict::Interrupted
    }
}

// Hints never override a verification decision or grant another attempt automatically.
fn command_hint(pcm: &[i16]) -> Verdict {
    let e: Vec<_> = pcm
        .chunks_exact(320)
        .map(|s| pcm::power(s) / 320.0)
        .collect();
    let peak = e.iter().copied().fold(0.0, f64::max);
    let mut sorted = e.clone();
    sorted.sort_unstable_by(f64::total_cmp);
    let floor = sorted[e.len() / 8];
    let cut = (peak * 0.0036).max(160.0 * 160.0);
    let active = e.iter().filter(|&&v| v > cut).count();
    if peak < 100.0 * 100.0 {
        Verdict::Silent
    } else if peak < 480.0 * 480.0 {
        Verdict::Quiet
    } else if pcm.iter().filter(|s| s.unsigned_abs() >= 32760).count() > active * 320 / 100 {
        Verdict::Clipped
    } else if floor * 9.0 > peak {
        Verdict::Noisy
    } else if active < 16 {
        Verdict::Short
    } else if e[0] > peak / 4.0 {
        Verdict::Start
    } else if e[e.len() - 1] > peak / 4.0 {
        Verdict::End
    } else {
        Verdict::Retry
    }
}

/// Signal quality only. A usable level is never speaker verification.
/// This flow has no enrollment, upload, action, or transcript capability.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
#[repr(i32)]
pub enum Level {
    Interrupted = 0,
    Quiet = 1,
    Clipped = 2,
    Short = 3,
    Noisy = 4,
    Usable = 5,
    Overlap = 6,
}

pub fn microphone_level(samples: &[i16]) -> Level {
    if samples.is_empty() || samples.len() > 9 * crate::RATE {
        return Level::Interrupted;
    }
    if samples.len() < 5_120 {
        return Level::Short;
    }
    match command_hint(samples) {
        Verdict::Quiet | Verdict::Silent => Level::Quiet,
        Verdict::Clipped => Level::Clipped,
        Verdict::Short | Verdict::Start | Verdict::End => Level::Short,
        Verdict::Noisy => Level::Noisy,
        Verdict::Retry if crate::concurrent_speech(samples) => Level::Overlap,
        Verdict::Retry => Level::Usable,
        _ => Level::Interrupted,
    }
}
