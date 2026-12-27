use goldy_voice::{self as voice, Embedding, Verdict, VoiceProfile};
use jni::{
    JNIEnv,
    objects::{JByteArray, JFloatArray, JObject, JString, JValue},
    sys::{jboolean, jint, jstring},
};
use std::{
    panic::{AssertUnwindSafe, catch_unwind},
    ptr,
};
use zeroize::{Zeroize, Zeroizing};

#[unsafe(no_mangle)]
pub extern "system" fn Java_in_goldenskaraoke_sankalp_GoldyRust_dispatch(
    mut env: JNIEnv,
    _receiver: JObject,
    raw: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let request: String = env.get_string(&raw).ok()?.into();
        let result = super::dispatch(request.as_bytes());
        env.new_string(result).ok().map(|s| s.into_raw())
    }))
    .ok()
    .flatten()
    .unwrap_or(ptr::null_mut())
}

// CPU inference stays in the on-device ONNX session. No thread-local reference
// escapes and both arrays crossing JNI are cleared after every window.
fn embedding(env: &mut JNIEnv, encoder: &JObject, samples: &[f32]) -> Option<Embedding> {
    let input = env.new_float_array(samples.len().try_into().ok()?).ok()?;
    env.set_float_array_region(&input, 0, samples).ok()?;
    let value = env
        .call_method(
            encoder,
            "encode",
            "([F)[F",
            &[JValue::Object(input.as_ref())],
        )
        .ok()?; // With a pending Java exception, return immediately. The encoder wipes its input in finally.
    env.set_float_array_region(&input, 0, &vec![0.0; samples.len()])
        .ok()?;
    let output = JFloatArray::from(value.l().ok()?);
    if output.is_null() || env.get_array_length(&output).ok()? as usize != voice::DIM {
        return None;
    }
    let mut result = [0.0f32; voice::DIM];
    env.get_float_array_region(&output, 0, &mut result).ok()?;
    env.set_float_array_region(&output, 0, &[0.; voice::DIM])
        .ok()?;
    Some(result)
}

/// 0 rejects, 1 approves a command, 2 approves a wake, 3 approves Stop, 4 indicates overlap.
/// There is no conversion from either short approval to a command approval.
#[unsafe(no_mangle)]
pub extern "system" fn Java_in_goldenskaraoke_sankalp_GoldyRust_checkVoice(
    mut env: JNIEnv,
    _receiver: JObject,
    bytes: JByteArray,
    print: JString,
    speakers: JString,
    mode: jint,
    overlap: jboolean,
    encoder: JObject,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let len = env.get_array_length(&bytes).ok()?;
        if !(44..=3_000_000).contains(&len) || encoder.is_null() {
            return None;
        }
        let mut text: String = env.get_string(&print).ok()?.into();
        let mut pair: String = env.get_string(&speakers).ok()?.into();
        let profile = VoiceProfile::from_android(&text, &pair);
        text.zeroize();
        pair.zeroize();
        let profile = profile?;
        let bytes = Zeroizing::new(env.convert_byte_array(&bytes).ok()?);
        let pcm = Zeroizing::new(voice::parse_wav(&bytes)?);
        let mut infer = |samples: &[f32]| embedding(&mut env, &encoder, samples);
        Some(match mode {
            1 => match voice::verify_command(&profile, &pcm, overlap != 0, &mut infer) {
                Verdict::CommandMatch => 1,
                Verdict::Overlap => 4,
                _ => 0,
            },
            2 if voice::verify_wake(&profile, &pcm, &mut infer) => 2,
            3 if voice::verify_stop(&profile, &pcm, &mut infer) => 3,
            _ => 0,
        })
    }))
    .ok()
    .flatten()
    .unwrap_or(0)
}

/// The caller must still check the same explicit enrollment session before committing.
#[unsafe(no_mangle)]
pub extern "system" fn Java_in_goldenskaraoke_sankalp_GoldyRust_enrollVoice(
    mut env: JNIEnv,
    _receiver: JObject,
    bytes: JByteArray,
    encoder: JObject,
) -> jni::sys::jfloatArray {
    catch_unwind(AssertUnwindSafe(|| {
        let len = env.get_array_length(&bytes).ok()?;
        if !(256044..=3_000_000).contains(&len) || encoder.is_null() {
            return None;
        }
        let bytes = Zeroizing::new(env.convert_byte_array(&bytes).ok()?);
        let pcm = Zeroizing::new(voice::parse_wav(&bytes)?);
        let profile = voice::enroll(&pcm, &mut |samples| embedding(&mut env, &encoder, samples))?;
        let output = env
            .new_float_array((profile.print.len() + profile.speakers.len()) as i32)
            .ok()?;
        env.set_float_array_region(&output, 0, &profile.print)
            .ok()?;
        env.set_float_array_region(&output, profile.print.len() as i32, &profile.speakers)
            .ok()?;
        Some(output.into_raw())
    }))
    .ok()
    .flatten()
    .unwrap_or(ptr::null_mut())
}

/// Private adapter contract. This entry point can only return a decision. It has no click API.
#[unsafe(no_mangle)]
pub extern "system" fn Java_in_goldenskaraoke_sankalp_GoldyRust_resolveCursor(
    mut env: JNIEnv,
    _receiver: JObject,
    raw: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let text: String = env.get_string(&raw).ok()?.into();
        let result = goldy_core::cursor::resolve_mobile(&text);
        env.new_string(result).ok().map(|s| s.into_raw())
    }))
    .ok()
    .flatten()
    .unwrap_or(ptr::null_mut())
}

#[derive(Default)]
struct Stream {
    vad: voice::SpeechSegmenter,
    wake: Option<voice::WakeTemplate>,
    stop: Option<voice::WakeTemplate>,
}

impl Stream {
    fn from_patterns(wake: &str, stop: &str) -> Option<Self> {
        // Only paired patterns may end a recording early. Legacy wake1
        // stays eligible for a complete local match after the command gate.
        let paired = |text: &str| {
            if text.is_empty() {
                return Some(None);
            }
            let parsed = voice::WakeTemplate::parse(text)?;
            Some(parsed.is_paired().then_some(parsed))
        };
        Some(Self {
            wake: paired(wake)?,
            stop: paired(stop)?,
            ..Default::default()
        })
    }
}

thread_local! {
    // One Android recorder thread, one owned ring. No raw pointers cross JNI.
    static STREAM: std::cell::RefCell<Option<Stream>> = const { std::cell::RefCell::new(None) };
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_in_goldenskaraoke_sankalp_GoldyRust_resetStream(
    _env: JNIEnv,
    _receiver: JObject,
) {
    STREAM.with(|stream| stream.replace(None));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_in_goldenskaraoke_sankalp_GoldyRust_patterns(
    mut env: JNIEnv,
    _receiver: JObject,
    wake: JString,
    stop: JString,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(|| {
        let mut wake_text: String = env.get_string(&wake).ok()?.into();
        let mut stop_text: String = env.get_string(&stop).ok()?.into();
        let next = Stream::from_patterns(&wake_text, &stop_text);
        wake_text.zeroize();
        stop_text.zeroize();
        let valid = next.is_some();
        STREAM.with(|stream| stream.replace(next));
        Some(u8::from(valid))
    }))
    .ok()
    .flatten()
    .unwrap_or(0)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_in_goldenskaraoke_sankalp_GoldyRust_matches(
    mut env: JNIEnv,
    _receiver: JObject,
    pattern: JString,
    wav: JByteArray,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(|| {
        if !(44..=288044).contains(&env.get_array_length(&wav).ok()?) {
            return None;
        }
        let mut text: String = env.get_string(&pattern).ok()?.into();
        let parsed = voice::WakeTemplate::parse(&text);
        text.zeroize();
        let bytes = Zeroizing::new(env.convert_byte_array(&wav).ok()?);
        Some(u8::from(parsed?.matches_wav(&bytes)))
    }))
    .ok()
    .flatten()
    .unwrap_or(0)
}

fn replacement_candidate(flags: jint, clip: &voice::Clip, local_stop: bool) -> bool {
    // The host must see an ordinary active turn (16), outstanding STT
    // (128) and a replaceable wake (512). Playback, muted audio, excluded
    // turns and context changes cannot become replacement candidates.
    let required = 16 | 128 | 512;
    flags & required == required
        && flags & (1 | 2 | 4 | 64 | 256) == 0
        && !clip.stop_only
        && !local_stop
        && !clip.early_wake
        && clip.pcm.len() <= 80000
}

// A successful read always fills metadata even when the clip isn't complete.
// metadata: next read size, last onset, RMS bits, emitted onset, restrictions, quiet frames.
#[unsafe(no_mangle)]
pub extern "system" fn Java_in_goldenskaraoke_sankalp_GoldyRust_readFrame(
    env: JNIEnv,
    _receiver: JObject,
    block: jni::objects::JShortArray,
    count: jint,
    now: jni::sys::jlong,
    flags: jint,
    metadata: jni::objects::JLongArray,
) -> jni::sys::jbyteArray {
    catch_unwind(AssertUnwindSafe(|| {
        STREAM.with(|state| {
            let mut state = state.borrow_mut();
            let Stream { vad, wake, stop } = state.as_mut()?;
            // Android marks a turn, account or interruption boundary before
            // the first read in the new context, including partial frames.
            if flags & 256 != 0 {
                vad.change_context();
            }
            if now < 0
                || count < 1
                || count as usize > vad.remaining()
                || env.get_array_length(&metadata).ok()? != 6
            {
                return None;
            }
            let mut input = Zeroizing::new([0i16; voice::FRAME]);
            let samples = &mut input[..count as usize];
            env.get_short_array_region(&block, 0, samples).ok()?;
            let config = voice::CaptureState {
                playing: flags & 1 != 0,
                cooling: flags & 2 != 0,
                muted: flags & 4 != 0,
                relaxed: flags & 8 != 0,
                in_turn: flags & 16 != 0,
                wake_first: flags & 32 != 0,
                paired: flags & 64 == 0 && (wake.is_some() || stop.is_some()),
            };
            let mut matched_wake = false;
            let mut clips = vad.push(samples, now as u64, config, &mut |p| {
                if flags & 64 != 0 {
                    return false;
                }
                matched_wake = wake.as_ref().is_some_and(|w| w.matches(p));
                matched_wake || stop.as_ref().is_some_and(|s| s.matches(p))
            });
            let mut values = [
                vad.remaining() as i64,
                vad.last_speech_ms() as i64,
                vad.level().to_bits() as i64,
                0,
                0,
                0,
            ];
            let output = if let Some(clip) = clips.pop() {
                let local_stop = flags & 128 != 0
                    && clip.pcm.len() <= 80000
                    && stop.as_ref().is_some_and(|s| s.matches(&clip.pcm));
                // During an in-flight follow-up only a complete, separately
                // matched phrase can request a new local speaker check.
                // Never shorten a follow-up or make it eligible for upload.
                let replacement = replacement_candidate(flags, &clip, local_stop)
                    && wake.as_ref().is_some_and(|w| w.matches(&clip.pcm));
                values[3] = clip.onset_ms as i64;
                values[4] = i64::from(clip.stop_only || local_stop)
                    | (i64::from(clip.early_wake) << 1)
                    | (i64::from(clip.early_wake && matched_wake) << 2)
                    | (i64::from(replacement) << 3);
                values[5] = clip.silent_frames as i64;
                let wav = Zeroizing::new(voice::encode_wav(&clip.pcm));
                env.byte_array_from_slice(&wav).ok()?.into_raw()
            } else {
                ptr::null_mut()
            };
            env.set_long_array_region(&metadata, 0, &values).ok()?;
            Some(output)
        })
    }))
    .ok()
    .flatten()
    .unwrap_or(ptr::null_mut())
}

#[cfg(test)]
mod tests {
    use super::{Stream, replacement_candidate, voice};

    #[test]
    fn replacement_must_be_a_complete_ordinary_follow_up() {
        let mut clip = voice::Clip {
            pcm: vec![0; 16000],
            onset_ms: 600,
            stop_only: false,
            early_wake: false,
            silent_frames: 9,
        };
        let ordinary = 16 | 128 | 512;
        assert!(replacement_candidate(ordinary, &clip, false));
        for bit in [1, 2, 4, 16, 64, 128, 256, 512] {
            assert!(!replacement_candidate(ordinary ^ bit, &clip, false));
        }
        assert!(!replacement_candidate(ordinary, &clip, true));
        clip.stop_only = true;
        assert!(!replacement_candidate(ordinary, &clip, false));
        clip.stop_only = false;
        clip.early_wake = true;
        assert!(!replacement_candidate(ordinary, &clip, false));
        clip.early_wake = false;
        clip.pcm.resize(80001, 0);
        assert!(!replacement_candidate(ordinary, &clip, false));
    }

    #[test]
    fn an_absent_optional_pattern_is_distinct_from_a_damaged_pair() {
        assert!(Stream::from_patterns("", "").is_some());
        for broken in ["wake2.", "wake3.invalid", "wake1.bad", "wake4.unsupported"] {
            assert!(Stream::from_patterns(broken, "").is_none());
            assert!(Stream::from_patterns("", broken).is_none());
        }
    }
}
