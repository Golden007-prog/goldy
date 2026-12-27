use crate::FRAME;

pub const RATE: usize = 16_000;
pub(crate) const MAX_SAMPLES: usize = RATE * 65;

fn header(samples: usize) -> [u8; 44] {
    let bytes = (samples * 2) as u32;
    let mut header = *b"RIFF....WAVEfmt \x10\0\0\0\x01\0\x01\0\x80>\0\0\0}\0\0\x02\0\x10\0data....";
    header[4..8].copy_from_slice(&(bytes + 36).to_le_bytes());
    header[40..44].copy_from_slice(&bytes.to_le_bytes());
    header
}

/// Accept only the recorder's canonical WAV layout. No compressed data or extra chunks.
pub fn parse_wav(bytes: &[u8]) -> Option<Vec<i16>> {
    if !(46..=44 + MAX_SAMPLES * 2).contains(&bytes.len())
        || !bytes.len().is_multiple_of(2)
        || bytes[..44] != header((bytes.len() - 44) / 2)
    {
        return None;
    }
    Some(
        bytes[44..]
            .chunks_exact(2)
            .map(|s| i16::from_le_bytes([s[0], s[1]]))
            .collect(),
    )
}

/// Returns an empty buffer for empty input or a recording beyond the host capture limit.
pub fn encode_wav(samples: &[i16]) -> Vec<u8> {
    if samples.is_empty() || samples.len() > MAX_SAMPLES {
        return Vec::new();
    }
    let mut out = Vec::with_capacity(44 + samples.len() * 2);
    out.extend_from_slice(&header(samples.len()));
    for s in samples {
        out.extend_from_slice(&s.to_le_bytes());
    }
    out
}

pub(crate) fn power(samples: &[i16]) -> f64 {
    samples.iter().map(|s| f64::from(*s).powi(2)).sum::<f64>()
}

/// For an already verified clip only. Keep at least 300 ms of low-energy tail and
/// never drop a pause inside an utterance. This performs no I/O.
pub fn upload_samples(samples: &[i16], silent_frames: usize) -> &[i16] {
    if !(4..=11).contains(&silent_frames)
        || !samples.len().is_multiple_of(FRAME)
        || samples.len() < (silent_frames + 2) * FRAME
    {
        return samples;
    }
    let quiet = samples
        .rchunks_exact(FRAME)
        .take(silent_frames)
        .take_while(|s| power(s) <= 160.0 * 160.0 * FRAME as f64)
        .count();
    &samples[..samples.len() - quiet.saturating_sub(3) * FRAME]
}

// Both stored binary formats are multiples of three bytes (21 bytes per frame
// or 384 little-endian floats). No padding or alternate spellings are valid.
fn encoding(url: bool) -> &'static base64::engine::GeneralPurpose {
    if url {
        &base64::prelude::BASE64_URL_SAFE_NO_PAD
    } else {
        &base64::prelude::BASE64_STANDARD_NO_PAD
    }
}

pub(crate) fn encode_blocks(data: &[u8], url: bool) -> String {
    use base64::Engine;
    debug_assert!(data.len().is_multiple_of(3));
    encoding(url).encode(data)
}

pub(crate) fn decode_blocks(encoded: &str, url: bool) -> Option<crate::Scratch<u8>> {
    use base64::Engine;
    if !encoded.len().is_multiple_of(4) || encoded.len() > 4500 {
        return None;
    }
    Some(crate::Scratch::new(encoding(url).decode(encoded).ok()?))
}
