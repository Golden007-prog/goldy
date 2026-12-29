use std::process::{Command, Stdio};
use zeroize::Zeroizing;

pub fn synth(voice: &str, text: &str) -> Zeroizing<Vec<i16>> {
    let raw = Command::new("ffmpeg")
        .args([
            "-v",
            "error",
            "-nostdin",
            "-f",
            "lavfi",
            "-i",
            &format!("flite=text='{text}':voice={voice}"),
            "-ar",
            "16000",
            "-f",
            "s16le",
            "-",
        ])
        .stderr(Stdio::inherit())
        .output()
        .expect("FFmpeg with the Flite filter is required.");
    assert!(raw.status.success() && raw.stdout.len() > 3200 && raw.stdout.len().is_multiple_of(2));
    let pcm = Zeroizing::new(raw.stdout);
    Zeroizing::new(
        pcm.chunks_exact(2)
            .map(|b| i16::from_le_bytes([b[0], b[1]]))
            .collect(),
    )
}

pub fn mix(a: &[i16], gain: f64, b: &[i16], volume: f64, delay: usize) -> Zeroizing<Vec<i16>> {
    Zeroizing::new(
        (0..a.len().max(b.len() + delay))
            .map(|i| {
                let first = f64::from(a.get(i).copied().unwrap_or(0));
                let second = f64::from(
                    i.checked_sub(delay)
                        .and_then(|j| b.get(j))
                        .copied()
                        .unwrap_or(0),
                );
                (first * gain + second * volume + 0.5).floor() as i16
            })
            .collect(),
    )
}
