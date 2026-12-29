//! A local veto for sustained, independent pitch tracks. Passing this heuristic
//! never establishes speaker identity. Similar pitches and room effects are ambiguous.
use crate::{
    RATE, Scratch,
    dsp::Spectrum,
    pcm::{MAX_SAMPLES, power},
};
use std::sync::LazyLock;

const FFT: usize = 1024;
const HALF: usize = FFT / 2;
const HOP: usize = 320;
static SPECTRUM: LazyLock<Spectrum> = LazyLock::new(|| Spectrum::new(HALF, FFT));

#[derive(Default, Clone, Copy)]
struct Peak {
    freq: f64,
    weight: f64,
}

fn peaks(frame: &[i16], min_power: f64, peaks: &mut Vec<Peak>) -> bool {
    // Low-pass before 2:1 decimation. The last filtered value needs sample 1024.
    let mut signal = [0.0; HALF];
    let mut energy = 0.0;
    for (i, s) in signal.iter_mut().enumerate() {
        let j = 2 * i;
        *s = (f64::from(frame[j]) + 2.0 * f64::from(frame[j + 1]) + f64::from(frame[j + 2])) * 0.25;
        energy += *s * *s;
    }
    if energy < min_power {
        return false;
    }
    let mut re = [0.0; FFT];
    let mut im = [0.0; FFT];
    SPECTRUM.measure(&mut re, &mut im, |i| signal[i]);
    let strongest = re[10..=454].iter().copied().fold(0.0, f64::max);
    if strongest <= 1.0 {
        return false;
    }
    peaks.clear();
    for i in 10..=440 {
        let (left, mid, right) = (re[i - 1], re[i], re[i + 1]);
        if mid <= left || mid < right || mid < strongest * 0.00035 {
            continue;
        }
        let floor = 0.25 * (re[i - 3] + re[i + 3] + re[i - 4] + re[i + 4]);
        if floor > mid * 0.32 {
            continue;
        }
        let delta = 0.5 * (left - right) / (left + right - 2.0 * mid);
        peaks.push(Peak {
            freq: (i as f64 + delta) * (RATE as f64 * 0.5 / FFT as f64),
            weight: (mid / strongest).powf(0.27) * (1.0 - 1.5 * floor / mid),
        });
        if peaks.len() == 160 {
            break;
        }
    }
    peaks.len() >= 4
}

/// Best pitch and harmonic mass. Exclude harmonics explained by the first voice.
fn pitch(peaks: &mut [Peak], primary: f64) -> Option<(f64, f64)> {
    let second = primary > 0.0;
    if second {
        for peak in peaks.iter_mut() {
            let p = peak.freq;
            if (p - primary * (p / primary).round_ties_even()).abs() < (p * 0.022).max(21.0) {
                peak.weight = 0.0;
            }
        }
    }
    let mut best = 0.0;
    let mut result = None;
    let mut fundamental = 0;
    for candidate in (60..=370).step_by(2) {
        let f = candidate as f64;
        if second {
            if f < 78.0 {
                continue;
            }
            while fundamental < peaks.len()
                && (peaks[fundamental].freq < f - 11.0 || peaks[fundamental].weight < 0.29)
            {
                fundamental += 1;
            }
            if fundamental == peaks.len() {
                break;
            }
            if peaks[fundamental].freq > f + 11.0 {
                continue;
            }
            let ratio = primary.max(f) / primary.min(f);
            if ratio < 1.145 || (ratio - ratio.round_ties_even()).abs() < 0.063 {
                continue;
            }
        }
        let mut harmonics = [0.0_f64; 17];
        for &Peak { freq: p, weight } in peaks.iter() {
            let h = (p / f + 0.5) as usize;
            if h > 16 {
                break;
            }
            if h == 0 || weight == 0.0 {
                continue;
            }
            let error = (p - f * h as f64).abs() / (p * 0.010).max(11.0);
            if error < 1.0 {
                harmonics[h] = harmonics[h].max(weight * (1.0 - error * error));
            }
        }
        let (mut hits, mut low, mut odd) = (0, 0, 0);
        let (mut mass, mut first) = (0.0, 0.0);
        for (h, &v) in harmonics.iter().enumerate().skip(1) {
            if v > 0.09 {
                hits += 1;
                if h <= 6 {
                    low += 1;
                }
                if h % 2 == 1 {
                    odd += 1;
                }
            }
            if h <= 4 {
                first += v;
            }
            mass += v;
        }
        if second {
            if harmonics[1] < 0.29 || first < 0.30 || (hits < 2 && harmonics[1] < 0.5) {
                continue;
            }
            if hits < 2 {
                mass *= 0.74;
            }
        } else if (hits < 3 && harmonics[1] < 0.65) || odd == 0 || low < 2 || first < 0.22 {
            continue;
        }
        let score = mass + 0.28 * first + 0.075 * low as f64 + 0.77 * harmonics[1];
        if score > best {
            best = score;
            result = Some((f, mass));
        }
    }
    result
}

fn overlaps(pcm: &[i16]) -> bool {
    let min_power = HALF as f64 * (0.18 * 0.18 * power(pcm) / pcm.len() as f64).max(60.0 * 60.0);
    let mut peaks_buf = Vec::with_capacity(160);
    let count = (pcm.len() - FFT - 1) / HOP + 1;
    let mut tracks = vec![(0.0, 0.0, 0.0); count];
    for (i, track) in tracks.iter_mut().enumerate() {
        if !peaks(&pcm[i * HOP..], min_power, &mut peaks_buf) {
            continue;
        }
        let total = peaks_buf.iter().map(|p| p.weight).sum::<f64>();
        if total < 1.0 {
            continue;
        }
        let Some((first, a)) = pitch(&mut peaks_buf, 0.0) else {
            continue;
        };
        let Some((second, b)) = pitch(&mut peaks_buf, first) else {
            continue;
        };
        let score = 100.0 * a.min(b) / total * ((a + b) / total / 0.65).min(1.0);
        *track = (first.min(second), first.max(second), score.min(26.0));
    }
    // At least three compatible frames are required for the veto.
    let close = |a: f64, b: f64| (a - b).abs() < 0.125 * a.max(b);
    tracks.iter().enumerate().any(|(i, &(a, b, score))| {
        score != 0.0
            && tracks[i.saturating_sub(3)..(i + 4).min(count)]
                .iter()
                .filter(|&&(x, y, _)| close(x, a) && close(y, b))
                .map(|t| t.2)
                .sum::<f64>()
                >= 60.0
    })
}

fn correlation(x: &[f32], lag: usize, start: usize, end: usize, step: usize) -> f64 {
    let (mut xx, mut yy, mut xy) = (0.0, 0.0, 0.0);
    for i in (start..end).step_by(step) {
        let (a, b) = (f64::from(x[i]), f64::from(x[i - lag]));
        xx += a * a;
        yy += b * b;
        xy += a * b;
    }
    xy / (xx * yy).max(1.0).sqrt()
}

fn after_echo_check(pcm: &[i16]) -> bool {
    let size = pcm.len().min(RATE * 5);
    let offset = (pcm.len() - size) / 2;
    let mut x = Scratch::new(vec![0.0_f32; size]);
    let mut energy = 0.0;
    for i in 2..size {
        let j = i + offset;
        let value =
            f64::from(pcm[j]) - 1.85 * f64::from(pcm[j - 1]) + 0.855 * f64::from(pcm[j - 2]);
        x[i] = value as f32;
        energy += value * value;
    }
    let bound = (2.0 * (energy / size as f64).sqrt()) as f32;
    for value in x.iter_mut() {
        *value = value.clamp(-bound, bound);
    }
    let mut lags = vec![0.0; 3201];
    let mut best = 0;
    let stride = (size / 1800).max(1);
    for lag in 480..=3200 {
        lags[lag] = correlation(&x, lag, lag + 2, size, stride);
        if lags[lag] > lags[best] {
            best = lag;
        }
    }
    if lags[best] < 0.205 {
        return true;
    }
    let mid = (size + best) / 2;
    let value = correlation(&x, best, best + 2, size, 1);
    if value < 0.22
        || correlation(&x, best, best + 2, mid, 1) < 0.11
        || correlation(&x, best, mid, size, 1) < 0.11
    {
        return true;
    }
    for k in (10..=40).step_by(3) {
        if (best - k >= 480 && value - lags[best - k] < 0.10)
            || (best + k <= 3200 && value - lags[best + k] < 0.10)
        {
            return true;
        }
    }
    // A likely reflection still needs to pass the same check after echo removal.
    let gain = (2.0 * value / (1.0 + (1.0 - 4.0 * value * value).max(0.0).sqrt())).min(0.6);
    let mut residual = Scratch::new(pcm.to_vec());
    for i in best..pcm.len() {
        residual[i] = (f64::from(pcm[i]) - gain * f64::from(residual[i - best])) as i16;
    }
    overlaps(&residual)
}

/// Returns true only for suspected overlap. Invalid/short inputs must be rejected
/// separately by the speaker gate.
pub fn concurrent_speech(pcm: &[i16]) -> bool {
    (5120..=MAX_SAMPLES).contains(&pcm.len())
        && overlaps(pcm)
        && (pcm.len() < 8192 || after_echo_check(pcm))
}
