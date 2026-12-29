//! Compatible comparison of saved wake1, wake2 and wake3 patterns. No command
//! can be authorized by a pattern. New pairs use both contour and full-band checks.
use crate::{Embedding, Scratch, Verdict, VoiceProfile, dsp::Spectrum, pcm, speaker};
use std::sync::LazyLock;

const FRAME: usize = 400;
const HOP: usize = 256;
const FFT: usize = 512;
const BANDS: usize = 20;
const STRIDE: usize = BANDS + 1;
const SCALE: i32 = 120;
const CONFIRM: f64 = 0.135;
const NEAR: f64 = 0.090;
const BOTH: f64 = 0.145;
const RAW_NEAR: f64 = 0.21;
const RAW_BOTH: f64 = 0.30;
const EDGES: [usize; 22] = [
    3, 6, 9, 12, 16, 20, 24, 29, 35, 42, 49, 57, 66, 76, 87, 100, 114, 130, 148, 168, 191, 217,
];
static SPECTRUM: LazyLock<Spectrum> = LazyLock::new(|| Spectrum::new(FRAME, FFT));

type Raw = [i8; STRIDE];
type Contour = [f64; STRIDE];

fn measure(signal: &[i16], frame: usize) -> [f64; BANDS] {
    let start = frame * HOP;
    let mut re = [0.0; FFT];
    let mut im = [0.0; FFT];
    SPECTRUM.measure(&mut re, &mut im, |i| {
        let j = start + i;
        let previous = if j == 0 {
            0.0
        } else {
            f64::from(signal[j - 1])
        };
        f64::from(signal[j]) - 0.97 * previous
    });
    std::array::from_fn(|b| {
        let (lo, mid, hi) = (EDGES[b], EDGES[b + 1], EDGES[b + 2]);
        let mut sum = 0.0;
        for (i, &p) in re[lo + 1..=mid].iter().enumerate() {
            sum += p * (i + 1) as f64 / (mid - lo) as f64;
        }
        for (i, &p) in re[mid + 1..hi].iter().enumerate() {
            sum += p * (hi - mid - 1 - i) as f64 / (hi - mid) as f64;
        }
        sum
    })
}

fn informative(raw: &[Raw], paired: bool) -> bool {
    let (mut voiced, mut gap, mut low, mut high) = (0, 0, SCALE, 0);
    let mut sum = [0_i32; BANDS];
    for frame in raw {
        let energy = i32::from(frame[BANDS]);
        let mut norm = 0;
        for b in 0..BANDS {
            let x = i32::from(frame[b]);
            sum[b] += x;
            norm += x * x;
        }
        if energy == 0 {
            gap += 1;
            if norm != 0 || gap > if paired { 26 } else { 15 } {
                return false;
            }
        } else {
            if !(1..=SCALE).contains(&energy) || !(13_500..=15_300).contains(&norm) {
                return false;
            }
            gap = 0;
            voiced += 1;
            low = low.min(energy);
            high = high.max(energy);
        }
    }
    if voiced < 18 || voiced * 2 < raw.len() || high != SCALE || high - low < 28 {
        return false;
    }
    let power = sum.iter().map(|s| f64::from(*s).powi(2)).sum::<f64>();
    power / ((voiced * voiced) as f64 * f64::from(SCALE * SCALE)) < 0.88
}

fn shape(signal: &[i16], paired: bool) -> Result<Scratch<Raw>, Verdict> {
    let (min, max, limit) = if paired {
        (20, 156, 144_000)
    } else {
        (22, 111, 64_000)
    };
    if !(FRAME..=limit).contains(&signal.len()) {
        return Err(Verdict::Interrupted);
    }
    let clipped = signal.iter().filter(|s| s.unsigned_abs() >= 32760).count();
    if clipped > signal.len() / 100 {
        return Err(Verdict::Clipped);
    }
    let volume: Vec<_> = signal
        .windows(FRAME)
        .step_by(HOP)
        .map(|x| (pcm::power(x) / FRAME as f64).sqrt())
        .collect();
    let peak = volume.iter().copied().fold(0.0, f64::max);
    if peak < 100.0 {
        return Err(Verdict::Silent);
    }
    if peak < 480.0 {
        return Err(Verdict::Quiet);
    }
    let floor = if paired {
        let mut sorted = volume.clone();
        sorted.sort_unstable_by(f64::total_cmp);
        sorted[sorted.len() / 8]
    } else {
        0.0
    };
    if floor * 3.0 > peak {
        return Err(Verdict::Noisy);
    }
    let cut = (peak * 0.075).max(110.0).max(floor * 1.85);
    let first = volume
        .iter()
        .position(|&x| x >= cut)
        .ok_or(Verdict::Silent)?;
    let last = volume
        .iter()
        .rposition(|&x| x >= cut)
        .ok_or(Verdict::Silent)?;
    let length = last - first + 1;
    if length < min {
        return Err(Verdict::Short);
    }
    if length > max {
        return Err(Verdict::Long);
    }
    if paired && clipped > length * HOP / 100 {
        return Err(Verdict::Clipped);
    }

    let mut room = [0.0; BANDS];
    if paired && floor > 4.0 {
        let mut used = 0;
        for (i, &level) in volume.iter().enumerate() {
            if level > floor * 1.2 || level >= cut {
                continue;
            }
            for (dst, p) in room.iter_mut().zip(measure(signal, i)) {
                *dst += p;
            }
            used += 1;
            if used == 24 {
                break;
            }
        }
        if used > 0 {
            for p in &mut room {
                *p /= used as f64;
            }
        }
    }
    let mut gap = 0;
    let mut raw = Scratch::new(vec![[0_i8; STRIDE]; length]);
    for frame in first..=last {
        if volume[frame] < cut {
            gap += 1;
            if gap > if paired { 26 } else { 15 } {
                return Err(Verdict::Split);
            }
            continue;
        }
        gap = 0;
        let out = &mut raw[frame - first];
        out[BANDS] = ((volume[frame] / peak).sqrt() * SCALE as f64).round() as i8;
        let mut bands = measure(signal, frame);
        let mut total = 0.0;
        for b in 0..BANDS {
            if room[b] > 0.0 {
                let fraction = bands[b] / (bands[b] + 3.0 * room[b]);
                bands[b] *= fraction * fraction;
            }
            total += bands[b];
        }
        if total <= 0.0 {
            return Err(Verdict::Unclear);
        }
        let mut mean = 0.0;
        for p in &mut bands {
            *p = (1.0 + 500.0 * *p / total).ln();
            mean += *p / BANDS as f64;
        }
        let mut norm = 0.0;
        for p in &mut bands {
            *p -= mean;
            norm += *p * *p;
        }
        if norm < 0.01 {
            return Err(Verdict::Unclear);
        }
        let scale = SCALE as f64 / norm.sqrt();
        // Kotlin roundToInt rounds half-way values towards positive infinity.
        for b in 0..BANDS {
            out[b] = (bands[b] * scale + 0.5).floor() as i8;
        }
    }
    if !informative(&raw, paired) {
        return Err(Verdict::Unclear);
    }
    if !paired {
        return Ok(raw);
    }
    // Validate the entire time span before omitting interior silence.
    let compressed = Scratch::new(raw.iter().filter(|f| f[BANDS] != 0).copied().collect());
    if compressed.len() < 20 {
        return Err(Verdict::Short);
    }
    Ok(compressed)
}

fn smooth(raw: &[Raw]) -> Scratch<Contour> {
    let mut out = Scratch::new(vec![[0.0; STRIDE]; raw.len()]);
    for (i, frame) in out.iter_mut().enumerate() {
        let mut pooled = [0_i32; BANDS];
        let (mut weight, mut energy) = (0, 0);
        for (t, v) in raw.iter().enumerate().take(i + 3).skip(i.saturating_sub(2)) {
            let w = 3 - i.abs_diff(t) as i32;
            weight += w;
            energy += w * i32::from(v[BANDS]);
            for b in 0..BANDS {
                pooled[b] += w * i32::from(v[b]);
            }
        }
        let mut norm = 0.0;
        for (k, slot) in frame.iter_mut().take(BANDS).enumerate() {
            let mut sum = 0;
            for (b, &band) in pooled
                .iter()
                .enumerate()
                .take(k + 4)
                .skip(k.saturating_sub(3))
            {
                sum += (4 - k.abs_diff(b) as i32) * band;
            }
            *slot = f64::from(sum);
            norm += *slot * *slot;
        }
        let scale = (norm + 1e-9).sqrt();
        for slot in &mut frame[..BANDS] {
            *slot /= scale;
        }
        frame[BANDS] = energy as f64 / (weight * SCALE) as f64;
    }
    out
}

// Dynamic time warping with both endpoints fixed and the original 18% alignment band.
fn align<T>(a: &[T], b: &[T], paired: bool, cutoff: f64, cost: impl Fn(&T, &T) -> f64) -> f64 {
    let (n, m) = (a.len(), b.len());
    let tempo = if paired { 1.65 } else { 1.4 };
    if n.min(m) as f64 * tempo < n.max(m) as f64 {
        return f64::INFINITY;
    }
    let mut prev = vec![f64::INFINITY; m + 1];
    let mut row = vec![0.0; m + 1];
    prev[0] = 0.0;
    let width = (0.18 * m as f64 * n as f64) as usize;
    for i in 1..=n {
        row.fill(f64::INFINITY);
        let start = (i * m).saturating_sub(width).div_ceil(n).max(1);
        let end = ((i * m + width) / n).min(m);
        let mut best = f64::INFINITY;
        for j in start..=end {
            row[j] = cost(&a[i - 1], &b[j - 1]) + prev[j - 1].min(prev[j].min(row[j - 1]) + 0.035);
            best = best.min(row[j]);
        }
        if best * 2.0 / (m + n) as f64 > cutoff {
            return f64::INFINITY;
        }
        std::mem::swap(&mut prev, &mut row);
    }
    prev[m] * 2.0 / (m + n) as f64
}

fn distance(a: &[Raw], b: &[Raw], paired: bool, cutoff: f64) -> f64 {
    align(a, b, paired, cutoff, |x, y| {
        if x[BANDS] == 0 && y[BANDS] == 0 {
            return 0.0;
        }
        let dot: i32 = (0..BANDS).map(|i| i32::from(x[i]) * i32::from(y[i])).sum();
        (1.0 - dot as f64 / (SCALE * SCALE) as f64).max(0.0)
            + 0.3 * x[BANDS].abs_diff(y[BANDS]) as f64 / SCALE as f64
    })
}

fn contour_distance(a: &[Contour], b: &[Contour], cutoff: f64) -> f64 {
    align(a, b, true, cutoff, |x, y| {
        let dot: f64 = (0..BANDS).map(|i| x[i] * y[i]).sum();
        (1.0 - dot).max(0.0) * (x[BANDS] * y[BANDS]).sqrt() + 0.20 * (x[BANDS] - y[BANDS]).abs()
    })
}

fn checksum(bytes: &[u8]) -> String {
    let (mut a, mut b) = (1_u32, 0_u32);
    for &v in bytes {
        a = (a + u32::from(v)) % 65521;
        b = (b + a) % 65521;
    }
    format!("{:x}", (b << 16) + a)
}

struct Witness {
    bands: Scratch<Raw>,
    contour: Scratch<Contour>,
}

impl Witness {
    fn new(bands: Scratch<Raw>) -> Self {
        let contour = smooth(&bands);
        Self { bands, contour }
    }

    fn decode(text: &str, check: &str, paired: bool) -> Option<Self> {
        let bytes = pcm::decode_blocks(text, true)?;
        let allowed = if paired { 20..=156 } else { 22..=111 };
        if !bytes.len().is_multiple_of(STRIDE)
            || !allowed.contains(&(bytes.len() / STRIDE))
            || checksum(&bytes) != check
        {
            return None;
        }
        let raw = Scratch::new(
            bytes
                .chunks_exact(STRIDE)
                .map(|frame| std::array::from_fn(|i| frame[i] as i8))
                .collect(),
        );
        if !informative(&raw, paired) {
            return None;
        }
        Some(Self::new(raw))
    }

    fn encode(&self) -> String {
        let bytes = Scratch::new(self.bands.iter().flatten().map(|x| *x as u8).collect());
        format!("{}.{}", pcm::encode_blocks(&bytes, true), checksum(&bytes))
    }

    fn agrees(&self, other: &Self) -> bool {
        contour_distance(&self.contour, &other.contour, CONFIRM) <= CONFIRM
            && distance(&self.bands, &other.bands, true, RAW_BOTH) <= RAW_BOTH
    }
}

pub struct WakeTemplate {
    first: Witness,
    second: Option<Witness>,
    smooth: bool,
}

impl WakeTemplate {
    /// Validate version, data, shape checksums and pair consistency before use.
    pub fn parse(text: &str) -> Option<Self> {
        if text.len() > 9000 {
            return None;
        }
        let mut fields = text.split('.');
        let (paired, smooth) = match fields.next()? {
            "wake1" if text.len() <= 3200 => (false, false),
            "wake2" => (true, false),
            "wake3" => (true, true),
            _ => return None,
        };
        let first = Witness::decode(fields.next()?, fields.next()?, paired)?;
        let second = if paired {
            let other = Witness::decode(fields.next()?, fields.next()?, true)?;
            let consistent = if smooth {
                first.agrees(&other)
            } else {
                distance(&first.bands, &other.bands, true, CONFIRM) <= CONFIRM
            };
            if !consistent {
                return None;
            }
            Some(other)
        } else {
            None
        };
        if fields.next().is_some() {
            return None;
        }
        Some(Self {
            first,
            second,
            smooth,
        })
    }

    pub fn is_paired(&self) -> bool {
        self.second.is_some()
    }

    pub fn serialize(&self) -> String {
        match &self.second {
            Some(other) => format!(
                "wake{}.{}.{}",
                if self.smooth { 3 } else { 2 },
                self.first.encode(),
                other.encode()
            ),
            None => format!("wake1.{}", self.first.encode()),
        }
    }

    /// A stop and a wake cannot be learned as the same pattern.
    pub fn conflicts(&self, other: &Self) -> bool {
        std::iter::once(&self.first).chain(&self.second).any(|a| {
            std::iter::once(&other.first).chain(&other.second).any(|b| {
                distance(&a.bands, &b.bands, true, CONFIRM) <= CONFIRM
                    || ((self.smooth || other.smooth)
                        && contour_distance(&a.contour, &b.contour, CONFIRM) <= CONFIRM)
            })
        })
    }

    pub fn matches(&self, pcm: &[i16]) -> bool {
        self.check(pcm).is_ok()
    }

    pub fn matches_wav(&self, wav: &[u8]) -> bool {
        wav.len() <= 288_044
            && pcm::parse_wav(wav).is_some_and(|samples| self.matches(&Scratch::new(samples)))
    }

    pub(crate) fn check(&self, pcm: &[i16]) -> Result<(), Verdict> {
        let raw = shape(pcm, self.is_paired())?;
        let accepted = match &self.second {
            None => distance(&self.first.bands, &raw, false, 0.095) <= 0.095,
            Some(second) if !self.smooth => {
                let a = distance(&self.first.bands, &raw, true, BOTH);
                let limit = if a <= NEAR { BOTH } else { NEAR };
                a <= BOTH && distance(&second.bands, &raw, true, limit) <= limit
            }
            Some(second) => self.match_contour(second, &raw),
        };
        if accepted {
            Ok(())
        } else {
            Err(Verdict::Phrase)
        }
    }

    fn match_contour(&self, other: &Witness, probe: &[Raw]) -> bool {
        let candidate = smooth(probe);
        let a = contour_distance(&self.first.contour, &candidate, 0.25);
        if a > 0.25 {
            return false;
        }
        let b = contour_distance(
            &other.contour,
            &candidate,
            if a <= NEAR { 0.25 } else { NEAR },
        );
        if a.min(b) > NEAR || a.max(b) > 0.25 {
            return false;
        }
        let x = distance(&self.first.bands, probe, true, 0.35);
        if x > 0.35 {
            return false;
        }
        let y = distance(&other.bands, probe, true, 0.35);
        let (near, both) = (x.min(y), x.max(y));
        if a.max(b) <= BOTH && near <= RAW_NEAR && both <= RAW_BOTH {
            return true;
        }
        if distance(&self.first.bands, &other.bands, true, 0.18) <= 0.18 {
            return false;
        }
        if a.max(b) <= BOTH && near <= 0.23 && both <= 0.265 {
            return true;
        }
        both <= 0.35 && ((x <= 0.20 && a <= NEAR) || (y <= 0.20 && b <= NEAR))
    }
}

/// An explicit, temporary setup session. Keep at most the first verified shape
/// and one alternate while trying to obtain two agreeing takes.
#[derive(Default)]
pub struct Calibration {
    first: Option<Witness>,
    second: Option<Witness>,
}

impl Calibration {
    pub fn clear(&mut self) {
        self.first = None;
        self.second = None;
    }

    /// Ok(None) asks for the confirmation take. Each take must independently
    /// pass the isolated speaker check. Discard this session when the account changes.
    pub fn add(
        &mut self,
        pcm: &[i16],
        profile: &VoiceProfile,
        infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
    ) -> Result<Option<WakeTemplate>, Verdict> {
        let next = shape(pcm, true)?;
        speaker::phrase(profile, pcm, false, infer)?;
        self.add_verified(Witness::new(next))
    }

    fn add_verified(&mut self, next: Witness) -> Result<Option<WakeTemplate>, Verdict> {
        let Some(first) = &self.first else {
            self.first = Some(next);
            return Ok(None);
        };
        let prior = if first.agrees(&next) {
            self.first.take()
        } else if self
            .second
            .as_ref()
            .is_some_and(|other| other.agrees(&next))
        {
            self.second.take()
        } else {
            self.second = Some(next);
            return Err(Verdict::Phrase);
        };
        self.clear();
        Ok(Some(WakeTemplate {
            first: prior.ok_or(Verdict::Interrupted)?,
            second: Some(next),
            smooth: true,
        }))
    }
}

#[cfg(test)]
mod tests;
