//! Local CPU model replay against the fixed development probes from
//! goldy-voice's Kotlin/JNI comparison. No JVM, microphone or provider calls.
use goldy_inference::Encoder;
use goldy_voice::{
    Calibration, CaptureState, Embedding, SpeechSegmenter, TrialMode, Verdict, VoiceProfile,
    WakeTemplate, encode_wav, enroll,
    policy::{LocalDecision, Phrases, Turn},
    rehearsal, rehearsal_while, verify_command,
};
use std::{
    cell::Cell,
    process::{Command, Stdio},
    time::Instant,
};
use zeroize::Zeroizing;

fn synth(voice: &str, text: &str) -> Zeroizing<Vec<i16>> {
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

fn mix(a: &[i16], gain: f64, b: &[i16], volume: f64, delay: usize) -> Zeroizing<Vec<i16>> {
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

fn teach(
    profile: &VoiceProfile,
    a: &[i16],
    b: &[i16],
    test: &[i16],
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> WakeTemplate {
    assert!(a != b && a != test && b != test);
    let mut session = Calibration::default();
    assert!(
        session
            .add(a, profile, infer)
            .expect("First setup take")
            .is_none()
    );
    session
        .add(b, profile, infer)
        .expect("Second setup take")
        .expect("Expected two matching takes")
}

fn streamed(
    pcm: &[i16],
    offset: usize,
    phrases: &Phrases<'_>,
    profile: &VoiceProfile,
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> LocalDecision {
    let mut input = Zeroizing::new(vec![0; 8000 + offset + pcm.len() + 19200]);
    input[8000 + offset..8000 + offset + pcm.len()].copy_from_slice(pcm);
    let mut stream = SpeechSegmenter::default();
    let flags = CaptureState {
        paired: true,
        wake_first: true,
        ..Default::default()
    };
    let mut verdict = LocalDecision::Ignore;
    let mut at = 0;
    while at < input.len() {
        let n = stream.remaining().min(input.len() - at).min(73 + at % 801);
        for clip in stream.push(&input[at..at + n], (at / 16) as u64, flags, &mut |v| {
            phrases.isolated(v)
        }) {
            assert_eq!(verdict, LocalDecision::Ignore);
            verdict = phrases.classify(&clip, Turn::WakeFirst, profile, infer, || true);
        }
        at += n;
    }
    verdict
}

fn main() -> Result<(), String> {
    let started = Instant::now();
    let mut engine = Encoder::new()?;
    println!(
        "CPU session creation and integrity checks took {} ms",
        started.elapsed().as_millis()
    );
    let again = Instant::now();
    let mut second = Encoder::new()?;
    println!(
        "Another encoder handle took {} µs",
        again.elapsed().as_micros()
    );
    assert!(engine.encode(&[0.0; 4800]).is_none());
    assert!(engine.encode(&[f32::NAN; 5120]).is_none());
    let mut timings = Vec::new();
    let mut infer = |samples: &[f32]| {
        let start = Instant::now();
        let output = engine
            .encode(samples)
            .expect("Valid model input was rejected.");
        timings.push(start.elapsed().as_micros());
        Some(output)
    };
    let voices = ["slt", "rms", "awb"];
    let commands: Vec<_> = voices.iter().map(|v| synth(v, "Point to Search")).collect();
    let (mut wake_hits, mut stop_hits, mut accepted, mut rejected, mut vetoes) = (0, 0, 0, 0, 0);
    let mut stop_misses = vec![];
    for (i, voice) in voices.iter().enumerate() {
        let reading = synth(
            voice,
            "My name is Goldy and I am learning to listen. Every morning we walk around the park together. The sun shines through the trees and the birds sing. In the evening we read a new book and plan for tomorrow.",
        );
        let enrolled = enroll(&reading, &mut infer).ok_or("Synthetic enrollment failed")?;
        let saved = Zeroizing::new(enrolled.to_android().ok_or("Profile conversion failed")?);
        let profile = VoiceProfile::from_android(&saved.0, &saved.1)
            .ok_or("Stored profile failed validation")?;
        let own = &commands[i];
        let foreign = &commands[(i + 1) % voices.len()];
        let alternate = synth(voice, "What time is it now");
        let wake = synth(voice, "Hey Goldy");
        let stop = synth(voice, "Goldy stop");
        let wake_pair = teach(
            &profile,
            &synth(voice, "Hey, Goldy."),
            &synth(voice, "Hey Gold E"),
            &wake,
            &mut infer,
        );
        let stop_pair = teach(
            &profile,
            &synth(voice, "Goldy, stop"),
            &synth(voice, "Gold E stop"),
            &stop,
            &mut infer,
        );
        let template = Zeroizing::new(wake_pair.serialize());
        for (sample, mode, expected) in [
            (own.as_slice(), TrialMode::default(), Verdict::CommandMatch),
            (
                wake.as_slice(),
                TrialMode::Wake(&template),
                Verdict::WakeMatch,
            ),
        ] {
            let mut bytes = encode_wav(sample);
            assert_eq!(
                rehearsal(&mut bytes, mode, Some(&profile), &mut infer),
                expected
            );
            assert!(bytes.iter().all(|b| *b == 0));
        }
        // Simulate closing the coach while a real, otherwise matching model
        // call finishes on another handle. No late result can grant a match.
        let active = Cell::new(true);
        let mut cancelled = encode_wav(own);
        let result = rehearsal_while(
            &mut cancelled,
            TrialMode::default(),
            Some(&profile),
            &mut |samples| {
                assert!(active.replace(false));
                Some(second.encode(samples).expect("Second encoder handle"))
            },
            || active.get(),
        );
        assert!(!active.get());
        assert_eq!(result, Verdict::Interrupted);
        assert!(cancelled.iter().all(|b| *b == 0));
        let phrases = Phrases {
            wake: Some(&wake_pair),
            stop: Some(&stop_pair),
        };
        for offset in (0..1600).step_by(160) {
            let a = streamed(&wake, offset, &phrases, &profile, &mut infer);
            let b = streamed(&stop, offset, &phrases, &profile, &mut infer);
            assert!(matches!(
                a,
                LocalDecision::Acknowledge | LocalDecision::Ignore
            ));
            assert!(matches!(b, LocalDecision::Pause | LocalDecision::Ignore));
            if a == LocalDecision::Acknowledge {
                wake_hits += 1;
            }
            if b == LocalDecision::Pause {
                stop_hits += 1;
            } else {
                stop_misses.push((*voice, offset));
            }
        }
        for good in [
            own,
            &alternate,
            &mix(own, 0.20, &[], 0.0, 0),
            &mix(own, 1.0, own, 0.32, 1280),
        ] {
            assert_eq!(
                verify_command(&profile, good, true, &mut infer),
                Verdict::CommandMatch
            );
            accepted += 1;
        }
        for negative in [
            foreign,
            &mix(&wake, 1.0, foreign, 1.0, wake.len() + 4800),
            &mix(&alternate, 1.0, foreign, 1.0, 4800),
            &mix(&alternate, 1.0, foreign, 0.5, 4800),
        ] {
            match verify_command(&profile, negative, true, &mut infer) {
                Verdict::Overlap => vetoes += 1,
                Verdict::Retry => {}
                other => panic!("Unexpected decision {other:?}"),
            }
            rejected += 1;
        }
    }
    println!(
        "Flite development settings: 3 enrolled, 6 matching and 3 interrupted private checks, {accepted} matching and {rejected} rejected command probes, {vetoes} overlap vetoes."
    );
    println!(
        "Segmented local wake {wake_hits}/30, stop {stop_hits}/30. Missed stop offsets {stop_misses:?}."
    );
    assert_eq!(wake_hits, 30);
    assert_eq!(stop_misses, [("awb", 1440)]);
    assert_eq!(vetoes, 2);
    let cold = timings.remove(0);
    timings.sort_unstable();
    let n = timings.len();
    println!(
        "CPU inference (microseconds), first {cold}, warm n={n}, p50 {}, p95 {}, worst {}",
        timings[n.div_ceil(2) - 1],
        timings[(95 * n).div_ceil(100) - 1],
        timings[n - 1]
    );
    Ok(())
}
