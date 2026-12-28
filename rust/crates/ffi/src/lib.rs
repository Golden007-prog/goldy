//! The C, JNI and Wasm layers own buffers, not app state or user credentials.
#![deny(unsafe_op_in_unsafe_fn)]
use goldy_core::{MAX_REQUEST, dispatch_json};
use std::{panic::catch_unwind, ptr, slice, str};
use zeroize::Zeroize;

#[cfg(not(any(target_os = "ios", target_arch = "wasm32")))]
mod android;

const DENIED: &str = r#"{"ok":false,"error":"Invalid request."}"#;
fn dispatch(bytes: &[u8]) -> String {
    catch_unwind(|| str::from_utf8(bytes).ok().map(dispatch_json))
        .ok()
        .flatten()
        .unwrap_or_else(|| DENIED.to_owned())
}

/// Local level feedback for the iOS recorder. Has no account or network input.
///
/// # Safety
/// The caller grants exclusive access to a valid aligned array of `count`
/// signed PCM16 samples. Lengths above nine seconds are never dereferenced.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn goldy_microphone_check(pcm: *mut i16, count: usize) -> i32 {
    if pcm.is_null() || count == 0 || count > 144_000 {
        return 0;
    }
    let samples = unsafe { slice::from_raw_parts_mut(pcm, count) };
    let verdict = catch_unwind(|| goldy_voice::microphone_level(samples) as i32).unwrap_or(0);
    samples.zeroize();
    verdict
}

/// Allocate an input/output span in the module's memory (also used from Deno/Wasm).
#[unsafe(no_mangle)]
pub extern "C" fn goldy_alloc(size: usize) -> *mut u8 {
    if size == 0 || size > MAX_REQUEST * 8 {
        return ptr::null_mut();
    }
    Box::into_raw(vec![0u8; size].into_boxed_slice()).cast()
}

/// # Safety
/// The arguments must be one live allocation returned by goldy_alloc with its exact size.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn goldy_free(bytes: *mut u8, size: usize) {
    if bytes.is_null() || size == 0 || size > MAX_REQUEST * 8 {
        return;
    }
    let mut data = unsafe { Box::from_raw(ptr::slice_from_raw_parts_mut(bytes, size)) };
    data.zeroize();
}

/// Dispatch one JSON operation. Returns the required byte count without a trailing NUL.
/// A short output buffer remains untouched; a null buffer can be used to query the size.
/// # Safety
/// Input and output must be disjoint live spans of the given lengths for this call.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn goldy_dispatch(
    input: *const u8,
    len: usize,
    output: *mut u8,
    capacity: usize,
) -> usize {
    if input.is_null() || len > MAX_REQUEST {
        return 0;
    }
    let input = unsafe { slice::from_raw_parts(input, len) };
    let mut result = dispatch(input);
    let needed = result.len();
    if !output.is_null() && capacity >= needed {
        unsafe { ptr::copy_nonoverlapping(result.as_ptr(), output, needed) }
    }
    result.zeroize();
    needed
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn local_input_check_wipes_valid_buffers_without_authorizing_any_command() {
        let mut signal = vec![0i16; 32000];
        for (i, v) in signal[8000..24000].iter_mut().enumerate() {
            *v = (6200. * (std::f64::consts::TAU * 165. * i as f64 / 16000.).sin()) as i16;
        }
        for (mut pcm, expected) in [
            (vec![1i16; 8000], 1),
            (vec![i16::MAX; 10000], 2),
            (vec![72i16; 480], 3),
            (vec![1100i16; 8000], 4),
            (signal, 5),
        ] {
            assert_eq!(
                unsafe { goldy_microphone_check(pcm.as_mut_ptr(), pcm.len()) },
                expected
            );
            assert!(pcm.iter().all(|x| *x == 0));
        }
        assert_eq!(unsafe { goldy_microphone_check(ptr::null_mut(), 10) }, 0);
    }

    #[test]
    fn c_abi_respects_capacity_and_rejects_invalid_utf8() {
        let input = br#"{"op":"version"}"#;
        let mut bytes = [0xaa; 256];
        unsafe {
            let n = goldy_dispatch(input.as_ptr(), input.len(), bytes.as_mut_ptr(), 1);
            assert!(n > 1 && n < bytes.len());
            assert!(bytes.iter().all(|c| *c == 0xaa));
            assert_eq!(
                goldy_dispatch(input.as_ptr(), input.len(), bytes.as_mut_ptr(), bytes.len()),
                n
            );
            assert!(
                str::from_utf8(&bytes[..n])
                    .unwrap()
                    .contains(goldy_core::VERSION)
            );
            assert_eq!(bytes[n], 0xaa);
            assert_eq!(goldy_dispatch(ptr::null(), 2, ptr::null_mut(), 0), 0);
            let p = goldy_alloc(128);
            assert!(!p.is_null());
            goldy_free(p, 128);
        }
        assert_eq!(dispatch(&[255, 254]), DENIED);
    }
}
