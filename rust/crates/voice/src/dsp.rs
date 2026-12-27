//! Shared Hann-windowed, zero-padded power spectrum. The shape and overlap
//! paths use the same radix-2 butterflies with different window and FFT sizes.
use std::f64::consts::TAU;

pub(crate) struct Spectrum {
    window: Vec<f64>,
    reversed: Vec<usize>,
    twiddle: Vec<(f64, f64)>,
}

impl Spectrum {
    pub fn new(frame: usize, size: usize) -> Self {
        debug_assert!(size.is_power_of_two() && frame <= size);
        Self {
            window: (0..frame)
                .map(|i| 0.5 - 0.5 * (TAU * i as f64 / (frame - 1) as f64).cos())
                .collect(),
            reversed: (0..frame)
                .map(|i| i.reverse_bits() >> (usize::BITS - size.ilog2()))
                .collect(),
            twiddle: (0..size / 2)
                .map(|i| {
                    let phase = TAU * i as f64 / size as f64;
                    (phase.cos(), -phase.sin())
                })
                .collect(),
        }
    }

    pub fn measure(&self, re: &mut [f64], im: &mut [f64], sample: impl Fn(usize) -> f64) {
        re.fill(0.0);
        im.fill(0.0);
        for (i, &index) in self.reversed.iter().enumerate() {
            re[index] = sample(i) * self.window[i];
        }
        let mut half = 1;
        while half < re.len() {
            let step = re.len() / (2 * half);
            for base in (0..re.len()).step_by(2 * half) {
                for j in 0..half {
                    let l = base + j;
                    let r = l + half;
                    let (cos, sin) = self.twiddle[j * step];
                    let tr = re[r] * cos - im[r] * sin;
                    let ti = re[r] * sin + im[r] * cos;
                    re[r] = re[l] - tr;
                    im[r] = im[l] - ti;
                    re[l] += tr;
                    im[l] += ti;
                }
            }
            half *= 2;
        }
        for i in 0..re.len() / 2 {
            re[i] = re[i] * re[i] + im[i] * im[i];
        }
    }
}
