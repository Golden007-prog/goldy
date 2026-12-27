//! Model-independent RedimNet windowing. The callback receives a peak-normalized
//! [1, samples] waveform and must return exactly one 192-dimensional embedding.
use crate::{
    MIN_SIMILARITY, RATE, Scratch, Verdict, extract_voiceprint, pcm, print, similarity, wipe,
};
use std::ops::Range;

pub const DIM: usize = 192;
pub type Embedding = [f32; DIM];
const FRAME: usize = 320;
const SHORT: usize = 85;
const LONG: usize = 165;
const STRIDE: usize = 90;
const MIN_WINDOW: usize = 16;
const PAUSE: usize = 15;
const CONSISTENCY: f32 = 0.36;
const COMMAND_FLOOR: f32 = 0.575;
pub const MAX_MODEL_SAMPLES: usize = (LONG + 4) * FRAME;

/// A profile is personal data. No Debug or automatic serialization implementation.
pub struct VoiceProfile {
    pub print: [f32; 20],
    /// Short prototype followed by long prototype.
    pub speakers: [f32; DIM * 2],
}

impl Drop for VoiceProfile {
    fn drop(&mut self) {
        wipe(&mut self.print);
        wipe(&mut self.speakers);
    }
}

impl VoiceProfile {
    /// Input fields of one account from goldy_v4_voice_bio. Do not mix slots.
    pub fn from_android(print_json: &str, speakers_base64: &str) -> Option<Self> {
        if !(41..=600).contains(&print_json.len())
            || !print_json.starts_with('[')
            || !print_json.ends_with(']')
            || speakers_base64.len() != 2048
        {
            return None;
        }
        let bytes = pcm::decode_blocks(speakers_base64, false)?;
        let mut profile = Self {
            print: serde_json::from_str(print_json).ok()?,
            speakers: [0.0; DIM * 2],
        };
        for (sample, b) in profile.speakers.iter_mut().zip(bytes.chunks_exact(4)) {
            *sample = f32::from_le_bytes(b.try_into().ok()?);
        }
        profile.valid().then_some(profile)
    }

    /// The caller is responsible for consent and account-scoped private storage.
    pub fn to_android(&self) -> Option<(String, String)> {
        if !self.valid() {
            return None;
        }
        let print = self
            .print
            .iter()
            .map(|v| format!("{v:.5}"))
            .collect::<Vec<_>>()
            .join(",");
        let packed = Scratch::new(self.speakers.iter().flat_map(|v| v.to_le_bytes()).collect());
        Some((format!("[{print}]"), pcm::encode_blocks(&packed, false)))
    }

    pub fn valid(&self) -> bool {
        print::valid(&self.print) && valid_pair(&self.speakers)
    }
}

fn valid_pair(pair: &[f32; DIM * 2]) -> bool {
    let (mut short, mut long, mut agreement) = (0.0, 0.0, 0.0);
    for i in 0..DIM {
        let a = f64::from(pair[i]);
        let b = f64::from(pair[DIM + i]);
        short += a * a;
        long += b * b;
        agreement += a * b;
    }
    (0.999..=1.001).contains(&short)
        && (0.999..=1.001).contains(&long)
        && agreement >= f64::from(CONSISTENCY)
}

fn unit(vector: &[f32]) -> Option<Embedding> {
    let power = vector.iter().map(|x| f64::from(*x).powi(2)).sum::<f64>();
    if vector.len() != DIM || !power.is_finite() || power < 1e-8 {
        return None;
    }
    let factor = 1.0 / power.sqrt();
    Some(std::array::from_fn(|i| {
        (f64::from(vector[i]) * factor) as f32
    }))
}

fn dot(a: &[f32], b: &Embedding) -> f32 {
    a.iter().zip(b).map(|(x, y)| x * y).sum()
}

fn voiced(pcm: &[i16]) -> Vec<usize> {
    if !(FRAME * MIN_WINDOW..=pcm::MAX_SAMPLES).contains(&pcm.len()) {
        return Vec::new();
    }
    let energy: Vec<_> = pcm
        .chunks_exact(FRAME)
        .map(|f| pcm::power(f) / FRAME as f64)
        .collect();
    let cut = (energy.iter().copied().fold(0.0, f64::max) * 0.0036).max(160.0 * 160.0);
    energy
        .iter()
        .enumerate()
        .filter_map(|(i, &e)| (e > cut).then_some(i))
        .collect()
}

fn embed(pcm: &[i16], infer: &mut impl FnMut(&[f32]) -> Option<Embedding>) -> Option<Embedding> {
    if pcm.is_empty() || pcm.len() > MAX_MODEL_SAMPLES {
        return None;
    }
    let peak = pcm.iter().map(|s| s.unsigned_abs()).max()?.max(1) as f32;
    let samples = Scratch::new(pcm.iter().map(|s| f32::from(*s) / peak).collect());
    let mut raw = infer(&samples)?;
    let out = unit(&raw);
    wipe(&mut raw);
    out
}

fn extract(
    pcm: &[i16],
    span: &Range<usize>,
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> Option<Embedding> {
    let samples = pcm.get(span.start * FRAME..(span.end * FRAME).min(pcm.len()))?;
    if samples.len() < MIN_WINDOW * FRAME {
        return None;
    }
    embed(samples, infer)
}

fn prototype(
    pcm: &[i16],
    frames: &[usize],
    length: usize,
    parts: usize,
    anchor: Option<&Embedding>,
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> Option<Embedding> {
    let mut refs: Vec<Embedding> = Vec::with_capacity(parts);
    let mut result = [0.0; DIM];
    let span = (*frames.last()? - frames[0]) as f64 - length as f64 + 4.0;
    for part in 0..parts {
        let center = (frames[0] as f64 + length as f64 / 2.0 - 2.0
            + span * part as f64 / (parts - 1) as f64)
            .round() as usize;
        let start = center.saturating_sub(length / 2);
        let end = center + length - length / 2;
        let region = start..end;
        if frames.iter().filter(|x| region.contains(*x)).count() < MIN_WINDOW {
            return None;
        }
        let v = extract(pcm, &region, infer)?;
        if let Some(long) = anchor {
            if dot(&v, long) < CONSISTENCY {
                return None;
            }
        } else {
            if refs.iter().any(|other| dot(&v, other) < CONSISTENCY) {
                return None;
            }
            refs.push(v);
        }
        for (x, sample) in result.iter_mut().zip(v) {
            *x += sample;
        }
    }
    unit(&result)
}

/// Explicit enrollment only. Require three mutually consistent long samples
/// and five shorter samples, each agreeing with the long prototype.
pub fn enroll(
    pcm: &[i16],
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> Option<VoiceProfile> {
    if !(8 * RATE..=pcm::MAX_SAMPLES).contains(&pcm.len()) {
        return None;
    }
    let frames = voiced(pcm);
    if frames.len() < 150 {
        return None;
    }
    let print = extract_voiceprint(pcm, 32)?;
    let long = prototype(pcm, &frames, LONG, 3, None, infer)?;
    let short = prototype(pcm, &frames, SHORT, 5, Some(&long), infer)?;
    let mut profile = VoiceProfile {
        print,
        speakers: [0.0; DIM * 2],
    };
    profile.speakers[..DIM].copy_from_slice(&short);
    profile.speakers[DIM..].copy_from_slice(&long);
    profile.valid().then_some(profile)
}

fn windows(frames: &[usize]) -> Option<Vec<Range<usize>>> {
    if frames.len() < MIN_WINDOW {
        return None;
    }
    let mut result = Vec::new();
    let mut begin = 0;
    while begin < frames.len() {
        let mut end = begin + 1;
        while end < frames.len() && frames[end] - frames[end - 1] < PAUSE {
            end += 1;
        }
        if end - begin < MIN_WINDOW {
            return None;
        }
        let span = frames[end - 1] - frames[begin] + 1;
        let count = if span <= STRIDE + MIN_WINDOW {
            1
        } else {
            span.div_ceil(STRIDE)
        };
        let context = if span > 150 { 11 } else { 17 };
        let width = LONG.min(span).min((span * context).div_ceil(count * 10));
        let mut cursor = begin;
        for part in 0..count {
            let offset = if count == 1 {
                0
            } else {
                (part as f32 * (span - width) as f32 / (count - 1) as f32).round() as usize
            };
            let start = frames[begin] + offset;
            while cursor < end && frames[cursor] < start {
                cursor += 1;
            }
            let i = cursor;
            let mut j = i;
            while j < end && frames[j] < start + width {
                j += 1;
            }
            if j - i < MIN_WINDOW {
                return None;
            }
            // At most two context frames per edge. Never borrow a neighbor's voice.
            let mut left = frames[i].saturating_sub(2);
            if i > 0 {
                left = left.max((frames[i - 1] + frames[i]).div_ceil(2));
            }
            let mut right = frames[j - 1] + 2;
            if j < frames.len() {
                right = right.min((frames[j - 1] + frames[j]) / 2);
            }
            result.push(left..right + 1);
        }
        begin = end;
    }
    Some(result)
}

fn command_profile(
    pair: &[f32; DIM * 2],
    pcm: &[i16],
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> Result<(), Verdict> {
    if !valid_pair(pair) {
        return Err(Verdict::SetUpVoice);
    }
    let mut spans = windows(&voiced(pcm)).ok_or(Verdict::Retry)?;
    let short = spans.len() == 1
        && (spans[0].end * FRAME).min(pcm.len()) - spans[0].start * FRAME <= SHORT * FRAME;
    let reference =
        unit(if short { &pair[..DIM] } else { &pair[DIM..] }).ok_or(Verdict::SetUpVoice)?;
    if spans.len() == 2
        && spans[1].start > spans[0].end
        && spans[1].len() <= SHORT
        && spans[1].len() <= spans[0].len() + MIN_WINDOW
    {
        spans.swap(0, 1);
    }
    let mut previous: Option<Embedding> = None;
    let mut total = 0.0;
    for span in &spans {
        let v = extract(pcm, span, infer).ok_or(Verdict::Unavailable)?;
        let score = dot(&reference, &v);
        if score < COMMAND_FLOOR || previous.as_ref().is_some_and(|old| dot(old, &v) < 0.35) {
            return Err(Verdict::Retry);
        }
        previous = Some(v);
        total += score;
    }
    if total / spans.len() as f32 >= COMMAND_FLOOR {
        Ok(())
    } else {
        Err(Verdict::Retry)
    }
}

/// Full command gate. A wake never enters this function as prior approval.
pub fn verify_command(
    profile: &VoiceProfile,
    pcm: &[i16],
    reject_overlap: bool,
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> Verdict {
    if !profile.valid() {
        return Verdict::SetUpVoice;
    }
    if !(FRAME * MIN_WINDOW..=pcm::MAX_SAMPLES).contains(&pcm.len()) {
        return Verdict::Retry;
    }
    let Some(probe) = extract_voiceprint(pcm, 5) else {
        return Verdict::Retry;
    };
    if similarity(&profile.print, &probe) < MIN_SIMILARITY {
        return Verdict::Retry;
    }
    if let Err(reason) = command_profile(&profile.speakers, pcm, infer) {
        return reason;
    }
    if reject_overlap && crate::concurrent_speech(pcm) {
        Verdict::Overlap
    } else {
        Verdict::CommandMatch
    }
}

// This gain adjustment is restricted to a separately matched, isolated local phrase.
fn wake_gain(pcm: &mut [i16]) {
    if !(4800..=144_000).contains(&pcm.len()) {
        return;
    }
    let mut levels: Vec<_> = pcm
        .chunks_exact(400)
        .map(|x| (pcm::power(x) / 400.0).sqrt())
        .collect();
    let peak = pcm[..levels.len() * 400]
        .iter()
        .map(|x| x.unsigned_abs())
        .max()
        .unwrap_or(0);
    let loudest = levels.iter().copied().fold(0.0, f64::max);
    if peak > 12_000 || !(440.0..=1800.0).contains(&loudest) {
        return;
    }
    levels.sort_unstable_by(f64::total_cmp);
    if levels[levels.len() / 8] > loudest / 5.0
        || levels.iter().filter(|&&v| v > loudest * 0.45).count() < 6
    {
        return;
    }
    let gain = 3.0_f64
        .min(2200.0 / loudest)
        .min(28_000.0 / f64::from(peak));
    if gain > 1.0 {
        for s in pcm {
            *s = (f64::from(*s) * gain) as i16;
        }
    }
}

fn wake_embedding(
    pair: &[f32; DIM * 2],
    pcm: &[i16],
    sim: f32,
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> Result<(), Verdict> {
    if !(4800..=144_000).contains(&pcm.len()) || !(0.0..=1.0).contains(&sim) || !valid_pair(pair) {
        return Err(Verdict::Retry);
    }
    let (each, mean) = if sim < MIN_SIMILARITY {
        (0.30, 0.36)
    } else {
        (0.25, 0.28)
    };
    for offset in [0, FRAME / 2] {
        let energy: Vec<_> = pcm[offset..].chunks_exact(FRAME).map(pcm::power).collect();
        let threshold =
            (160.0 * 160.0 * FRAME as f64).max(energy.iter().copied().fold(0.0, f64::max) * 0.0036);
        let first = energy
            .iter()
            .position(|&v| v >= threshold)
            .ok_or(Verdict::Retry)?;
        let last = energy
            .iter()
            .rposition(|&v| v >= threshold)
            .ok_or(Verdict::Retry)?;
        if !(14..=135).contains(&(last - first))
            || energy.iter().filter(|&&v| v >= threshold).count() < 12
        {
            return Err(Verdict::Retry);
        }
        let start = (offset + first * FRAME).saturating_sub(2 * FRAME);
        let end = (offset + (last + 3) * FRAME).min(pcm.len());
        let mut v = embed(&pcm[start..end], infer).ok_or(Verdict::Unavailable)?;
        let a = dot(&pair[..DIM], &v);
        let b = dot(&pair[DIM..], &v);
        wipe(&mut v);
        let margin = (a.min(b) - each).min((a + b) / 2.0 - mean);
        if margin >= 0.0 {
            return Ok(());
        }
        // Only a valid borderline measurement can be retried, once, 10 ms later.
        if margin < -0.03 {
            break;
        }
    }
    Err(Verdict::Retry)
}

pub(crate) fn phrase(
    profile: &VoiceProfile,
    pcm: &[i16],
    stop: bool,
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> Result<(), Verdict> {
    if !profile.valid() {
        return Err(Verdict::SetUpVoice);
    }
    if !(4800..=144_000).contains(&pcm.len()) {
        return Err(Verdict::Retry);
    }
    let mut sample = Scratch::new(pcm.to_vec());
    wake_gain(&mut sample);
    let probe = extract_voiceprint(&sample, 5).ok_or(Verdict::Retry)?;
    let sim = similarity(&profile.print, &probe);
    if stop && sim >= MIN_SIMILARITY {
        return Ok(());
    }
    wake_embedding(&profile.speakers, &sample, sim, infer)
}

/// Short speaker comparison for enrollment and local wake acknowledgment ONLY.
/// Acknowledgment additionally requires the user's paired wake pattern to match.
pub fn verify_wake(
    profile: &VoiceProfile,
    pcm: &[i16],
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> bool {
    phrase(profile, pcm, false, infer).is_ok()
}

/// This speaker check can only pause listening after the separate stop pattern matches.
pub fn verify_stop(
    profile: &VoiceProfile,
    pcm: &[i16],
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> bool {
    phrase(profile, pcm, true, infer).is_ok()
}

#[cfg(test)]
mod tests;
