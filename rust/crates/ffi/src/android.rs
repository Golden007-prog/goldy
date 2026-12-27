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
        let wake = voice::WakeTemplate::parse(&wake_text).filter(|p| p.is_paired());
        let stop = voice::WakeTemplate::parse(&stop_text).filter(|p| p.is_paired());
        wake_text.zeroize();
        stop_text.zeroize();
        STREAM.with(|stream| {
            stream.replace(Some(Stream {
                wake,
                stop,
                ..Default::default()
            }))
        });
        Some(1)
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
                values[3] = clip.onset_ms as i64;
                values[4] = i64::from(clip.stop_only || local_stop)
                    | (i64::from(clip.early_wake) << 1)
                    | (i64::from(clip.early_wake && matched_wake) << 2);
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
