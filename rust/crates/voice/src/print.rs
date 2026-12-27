//! The original 20-value acoustic filter. Its scalar measurements must not
//! outweigh a contradictory band envelope, and a pass alone never admits a command.
use crate::RATE;
use std::{f64::consts::TAU, sync::LazyLock};

pub const MIN_SIMILARITY: f32 = 0.86;
const FRAME: usize = 512;
const BINS: usize = 15;
const MAX_FRAMES: usize = 160;

pub(crate) fn valid(v: &[f32; 20]) -> bool {
    let power: f64 = v[5..].iter().map(|x| f64::from(*x).powi(2)).sum();
    v.iter().all(|x| x.is_finite())
        && (0.24..=1.28).contains(&v[0])
        && (0.0..=1.4).contains(&v[1])
        && (0.01..=3.99).contains(&v[2])
        && (0.03..=1.01).contains(&v[3])
        && (0.0..=4.0).contains(&v[4])
        && (0.95..=1.05).contains(&power)
}

pub fn similarity(reference: &[f32; 20], probe: &[f32; 20]) -> f32 {
    if !valid(reference) || !valid(probe) || !(0.70..=1.43).contains(&(probe[0] / reference[0])) {
        return 0.0;
    }
    let (mut dot, mut a, mut b, mut spectrum) = (0.0, 0.0, 0.0, 0.0);
    for i in 0..20 {
        let x = f64::from(reference[i]);
        let y = f64::from(probe[i]);
        dot += x * y;
        a += x * x;
        b += y * y;
        if i >= 5 {
            spectrum += x * y;
        }
    }
    if spectrum < 0.65 {
        0.0
    } else {
        (dot / (a * b).sqrt()).clamp(0.0, 1.0) as f32
    }
}

fn freq(bin: usize) -> f64 {
    140.0 + bin as f64 * 270.0
}

static WINDOW: LazyLock<Vec<f64>> = LazyLock::new(|| {
    (0..FRAME / 2)
        .map(|i| 0.5 - 0.5 * (TAU * (2 * i) as f64 / FRAME as f64).cos())
        .collect()
});
static PHASE: LazyLock<Vec<Vec<(f64, f64)>>> = LazyLock::new(|| {
    (0..BINS)
        .map(|b| {
            (0..FRAME / 2)
                .map(|i| (TAU * freq(b) / RATE as f64 * (2 * i) as f64).sin_cos())
                .collect()
        })
        .collect()
});

/// Use 32 voiced frames at enrollment, 5 when probing. The first 160 voiced
/// frames supply the legacy filter. The embedding gate still checks the whole clip.
pub fn extract_voiceprint(pcm: &[i16], min_frames: usize) -> Option<[f32; 20]> {
    if pcm.len() < 1600 || !(1..=MAX_FRAMES).contains(&min_frames) {
        return None;
    }
    let mut pitches = Vec::with_capacity(MAX_FRAMES);
    let mut bands = [0.0; BINS];
    let (mut zcr, mut centroid, mut count) = (0.0, 0.0, 0);
    for frame in pcm.chunks_exact(FRAME) {
        let energy = crate::pcm::power(frame) / (32768.0 * 32768.0);
        if (energy / FRAME as f64).sqrt() <= 0.015 {
            continue;
        }
        zcr += frame
            .windows(2)
            .filter(|w| (w[0] >= 0) != (w[1] >= 0))
            .count() as f64
            / FRAME as f64;
        let mut best = 0.0;
        let mut lag = 0;
        for delta in 42..=213 {
            let mut corr = 0.0;
            for i in (0..FRAME - delta).step_by(2) {
                corr += f64::from(frame[i]) * f64::from(frame[i + delta]);
            }
            if corr > best {
                best = corr;
                lag = delta;
            }
        }
        if lag > 0 {
            pitches.push(RATE as f64 / lag as f64);
        }
        let mut num = 0.0;
        let mut den = 1e-9;
        for (b, phases) in PHASE.iter().enumerate() {
            let (mut re, mut im) = (0.0, 0.0);
            for (i, &(sin, cos)) in phases.iter().enumerate() {
                let v = f64::from(frame[2 * i]) / 32768.0 * WINDOW[i];
                re += v * cos;
                im -= v * sin;
            }
            let mag = (re * re + im * im).sqrt();
            bands[b] += (1.0 + mag).ln();
            num += freq(b) * mag;
            den += mag;
        }
        centroid += num / den;
        count += 1;
        if count == MAX_FRAMES {
            break;
        }
    }
    if count < min_frames || pitches.len() < min_frames {
        return None;
    }
    let n = count as f64;
    let mean = pitches.iter().sum::<f64>() / pitches.len() as f64;
    let sd =
        (pitches.iter().map(|p| (p - mean).powi(2)).sum::<f64>() / pitches.len() as f64).sqrt();
    let low = bands[..5].iter().sum::<f64>() + 1e-6;
    let high = bands[10..].iter().sum::<f64>() + 1e-6;
    let mut out = [0.0; 20];
    out[0] = (mean / 300.0) as f32;
    out[1] = (sd / 120.0) as f32;
    out[2] = (zcr / n * 4.0) as f32;
    out[3] = (centroid / n / 4000.0) as f32;
    out[4] = (high / low).clamp(0.0, 4.0) as f32;
    let band_mean = bands.iter().map(|b| b / n).sum::<f64>() / BINS as f64;
    let norm = bands
        .iter()
        .fold(1e-6, |sum, b| sum + (b / n - band_mean).powi(2))
        .sqrt();
    for (i, b) in bands.iter().enumerate() {
        out[i + 5] = ((b / n - band_mean) / norm) as f32;
    }
    valid(&out).then_some(out)
}
