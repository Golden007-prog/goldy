//! Local Goldy voice processing. Audio is mono, signed 16-bit PCM at 16 kHz.
//!
//! The host supplies the existing RedimNet model as an inference callback. A missing
//! or invalid embedding fails closed. Sound similarity, a wake and a rehearsal are
//! never command authorization. See [policy] for binding commands to live state.
#![forbid(unsafe_code)]

mod dsp;
mod overlap;
mod pcm;
pub mod policy;
mod print;
mod speaker;
mod stream;
mod trial;
mod wake;

pub use overlap::concurrent_speech;
pub use pcm::{RATE, encode_wav, parse_wav, upload_samples};
pub use print::{MIN_SIMILARITY, extract_voiceprint, similarity};
pub use speaker::{
    DIM, Embedding, MAX_MODEL_SAMPLES, VoiceProfile, enroll, verify_command, verify_stop,
    verify_wake,
};
pub use stream::{COOLDOWN_MS, CaptureState, Clip, FRAME, SpeechSegmenter};
pub use trial::{Level, TrialMode, Verdict, microphone_level, rehearsal, rehearsal_while};
pub use wake::{Calibration, WakeTemplate};

// Zeroizing drops the backing allocation even when a verifier returns early.
type Scratch<T> = zeroize::Zeroizing<Vec<T>>;

fn wipe<T: zeroize::DefaultIsZeroes>(samples: &mut [T]) {
    zeroize::Zeroize::zeroize(samples);
}
