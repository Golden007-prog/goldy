//! Replicate the two predefined SpeakerReplay.java cohorts using the Rust CPU
//! encoder. Both contain the same correlated synthetic voices. No disk audio.
mod support;
use goldy_inference::Encoder;
use goldy_voice::{
    Calibration, CaptureState, Embedding, SpeechSegmenter, Verdict, VoiceProfile, WakeTemplate,
    encode_wav, enroll,
    policy::{LocalDecision, Phrases, Turn},
    verify_command, verify_stop, verify_wake,
};
use sha2::{Digest, Sha256};
use std::{
    collections::BTreeMap,
    io::Write,
    process::{Command, Stdio},
    time::Instant,
};
use support::{mix, synth};
use zeroize::Zeroizing;
type Pcm = Zeroizing<Vec<i16>>;

fn speed(pcm: &[i16], factor: f64) -> Pcm {
    Zeroizing::new(
        (0..(pcm.len() as f64 / factor) as usize)
            .map(|i| pcm[(i as f64 * factor) as usize])
            .collect(),
    )
}
fn tempo(pcm: &[i16], factor: &str) -> Pcm {
    let mut child = Command::new("ffmpeg")
        .args([
            "-v",
            "error",
            "-nostdin",
            "-f",
            "s16le",
            "-ar",
            "16000",
            "-ac",
            "1",
            "-i",
            "pipe:0",
            "-af",
            &format!("atempo={factor}"),
            "-f",
            "s16le",
            "-",
        ])
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .spawn()
        .expect("ffmpeg");
    let mut pipe = child.stdin.take().expect("input");
    let out = std::thread::scope(|s| {
        s.spawn(move || {
            let bytes = Zeroizing::new(
                pcm.iter()
                    .flat_map(|n| n.to_le_bytes())
                    .collect::<Vec<u8>>(),
            );
            pipe.write_all(&bytes).expect("tempo input");
        });
        child.wait_with_output().expect("tempo")
    });
    assert!(out.status.success() && out.stdout.len() >= 3200 && out.stdout.len().is_multiple_of(2));
    let bytes = Zeroizing::new(out.stdout);
    Zeroizing::new(
        bytes
            .chunks_exact(2)
            .map(|n| i16::from_le_bytes([n[0], n[1]]))
            .collect(),
    )
}
// Same deterministic background sequence as java.util.Random.nextInt(1001).
fn background(index: usize) -> Vec<i16> {
    let mut state = (81173 + index as u64) ^ 0x5deece66d;
    (0..20000)
        .map(|_| {
            loop {
                state = state.wrapping_mul(0x5deece66d).wrapping_add(11) & ((1 << 48) - 1);
                let bits = state >> 17;
                if bits - bits % 1001 + 1000 <= i32::MAX as u64 {
                    break (bits % 1001) as i16 - 500;
                }
            }
        })
        .collect()
}
fn paired(
    a: &[i16],
    b: &[i16],
    test: &[i16],
    owner: &VoiceProfile,
    encode: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> Option<WakeTemplate> {
    assert!(
        a != b && a != test && b != test,
        "Setup must have two separate takes."
    );
    let mut setup = Calibration::default();
    setup.add(a, owner, encode).ok()?;
    setup.add(b, owner, encode).ok()?
}
fn stream(
    pcm: &[i16],
    offset: usize,
    phrases: &Phrases<'_>,
    profile: &VoiceProfile,
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) -> (LocalDecision, bool) {
    let mut input = Zeroizing::new(vec![0; 8000 + offset + pcm.len() + 19200]);
    input[8000 + offset..8000 + offset + pcm.len()].copy_from_slice(pcm);
    let mut stream = SpeechSegmenter::default();
    let flags = CaptureState {
        paired: true,
        wake_first: true,
        ..Default::default()
    };
    let mut at = 0;
    while at < input.len() {
        let n = stream.remaining().min(input.len() - at).min(73 + at % 801);
        if let Some(clip) = stream
            .push(&input[at..at + n], (at / 16) as u64, flags, &mut |p| {
                phrases.isolated(p)
            })
            .first()
        {
            return (
                phrases.classify(clip, Turn::WakeFirst, profile, infer, || true),
                clip.early_wake && clip.silent_frames == 2,
            );
        }
        at += n;
    }
    (LocalDecision::Ignore, false)
}

#[derive(Default)]
struct Report {
    totals: BTreeMap<&'static str, (usize, usize)>,
    times: BTreeMap<&'static str, Vec<u128>>,
}
impl Report {
    fn record(&mut self, tag: &'static str, ok: bool) {
        let stat = self.totals.entry(tag).or_default();
        stat.0 += usize::from(ok);
        stat.1 += 1;
    }
    fn time(&mut self, tag: &'static str, start: Instant) {
        self.times
            .entry(tag)
            .or_default()
            .push(start.elapsed().as_nanos());
    }
    fn finish(mut self) {
        for (name, (accepted, n)) in &self.totals {
            println!("{name} accepted {accepted}/{n}")
        }
        for name in ["streamed", "streamed_stop", "wake"] {
            let accepted = self.totals.get(name).map_or(0, |v| v.0);
            println!("overall {name} accepted {accepted}/50");
        }
        for (name, times) in &mut self.times {
            times.sort_unstable();
            for p in [50, 95, 100] {
                let ms = times[(times.len() * p).div_ceil(100) - 1] as f64 / 1e6;
                println!("{name} p{p} {ms:.2} ms");
            }
        }
    }
}
fn main() -> Result<(), String> {
    let holdout = matches!(std::env::var("GOLDY_REPLAY_SET").as_deref(), Ok("held-out"));
    let questions = if holdout {
        [
            "Show me the way home",
            "How far is the moon",
            "A little left",
            "Could you give me an example of gravity in everyday life",
        ]
    } else {
        [
            "Point to Search",
            "What time is it now",
            "Open books",
            "Please tell me about the weather in the city tomorrow morning",
        ]
    };
    let voices = ["slt", "rms", "awb", "kal", "kal16"];
    let started = Instant::now();
    let mut engine = Encoder::new()?;
    println!(
        "session creation {:.2} ms",
        started.elapsed().as_secs_f64() * 1000.
    );
    let mut infer = |x: &[f32]| Some(engine.encode(x).expect("Valid model input"));
    println!(
        "{} settings",
        if holdout { "held-out" } else { "development" }
    );
    let mut hash = Sha256::new();
    let mut say = |i: usize, text: &str| {
        let raw = synth(voices[i], text);
        let pcm = if holdout {
            speed(&raw, [0.945, 1.045, 1.055, 0.96, 0.96][i])
        } else {
            raw
        };
        hash.update(&*Zeroizing::new(encode_wav(&pcm)));
        pcm
    };
    let samples: Vec<_> = (0..voices.len())
        .map(|i| {
            let wake = say(i, "Hey Goldy");
            (wake, questions.map(|q| say(i, q)))
        })
        .collect();
    let mut report = Report::default();
    for (i, (wake, own)) in samples.iter().enumerate() {
        let reading = say(
            i,
            "My name is Goldy and I am learning to listen. Every morning we walk around the park together. The sun shines through the trees and the birds sing. In the evening we read a new book and plan for tomorrow.",
        );
        let profile = enroll(&reading, &mut infer);
        report.record("enrolled", profile.is_some());
        let a = say(i, "Hey, Goldy.");
        let b = say(i, "Hey Gold E");
        let stop = say(i, "Goldy stop");
        let c = say(i, "Goldy, stop");
        let d = say(i, "Gold E stop");
        let Some(owner) = profile else { continue };
        let wake_pair = paired(&a, &b, wake, &owner, &mut infer);
        let stop_pair = paired(&c, &d, &stop, &owner, &mut infer);
        report.record("paired", wake_pair.is_some());
        report.record("stop_setup", stop_pair.is_some());
        let phrases = Phrases {
            wake: wake_pair.as_ref(),
            stop: stop_pair.as_ref(),
        };
        if let Some(stop_pair) = &stop_pair {
            report.record(
                "stop",
                stop_pair.matches(&stop) && verify_stop(&owner, &stop, &mut infer),
            );
            for offset in (0..1600).step_by(160) {
                let (decision, _) = stream(&stop, offset, &phrases, &owner, &mut infer);
                report.record("streamed_stop", decision == LocalDecision::Pause);
                report.record(
                    "streamed_stop_as_wake",
                    decision == LocalDecision::Acknowledge,
                );
                if decision != LocalDecision::Pause {
                    println!("missed stop {} {} ms", voices[i], offset / 16)
                }
            }
        }
        if let Some(pair) = &wake_pair {
            for offset in (0..1600).step_by(160) {
                let (decision, early) = stream(wake, offset, &phrases, &owner, &mut infer);
                let ok = decision == LocalDecision::Acknowledge;
                report.record("streamed", ok);
                if ok {
                    report.record("streamed_at_200ms", early);
                }
            }
            let mut probe = |name, x: &[i16]| {
                report.record(name, pair.matches(x) && verify_wake(&owner, x, &mut infer))
            };
            probe("noise_as_wake", &background(i));
            probe("stop_as_wake", &stop);
            probe("appended_as_wake", &mix(wake, 1., &own[0], 1., wake.len()));
            for wrong in own {
                probe("wrong_words_as_wake", wrong);
            }
        }

        for command in own {
            let fan: Vec<_> = (0..command.len())
                .map(|n| (270. * (std::f64::consts::TAU * 90. * n as f64 / 16000.).sin()) as i16)
                .collect();
            let mut test = |name, pcm: &[i16]| {
                let start = Instant::now();
                let ok = verify_command(&owner, pcm, true, &mut infer) == Verdict::CommandMatch;
                if name == "clean" {
                    report.time(name, start);
                }
                report.record(name, ok);
            };
            test("clean", command);
            test("quiet_20pct", &mix(command, 0.2, &[], 0., 0));
            test("echo_80ms", &mix(command, 1., command, 0.32, 1280));
            test("slow_and_lower", &speed(command, 0.92));
            test("fast_and_higher", &speed(command, 1.08));
            test("slower_tempo", &tempo(command, "0.90"));
            test("faster_tempo", &tempo(command, "1.10"));
            test("fan", &mix(command, 1., &fan, 1., 0));
        }
        for (j, (other, foreign)) in samples.iter().enumerate() {
            if i != j {
                let mut probe = |name, pcm: &[i16]| {
                    report.record(
                        name,
                        verify_command(&owner, pcm, true, &mut infer) == Verdict::CommandMatch,
                    )
                };
                if voices[i].starts_with("kal") && voices[j].starts_with("kal") {
                    probe("same_source_other_rate", &foreign[0]);
                    continue;
                }
                probe("different_setting", &foreign[0]);
                probe(
                    "handoff",
                    &mix(wake, 1., &foreign[0], 1., wake.len() + 4800),
                );
                probe("overlap", &mix(&own[1], 1., &foreign[0], 1., 4800));
                probe("quieter_overlap", &mix(&own[1], 1., &foreign[0], 0.5, 4800));
            }
            if let Some(template) = &wake_pair {
                for offset in (0..1600).step_by(160) {
                    let clip = mix(&[], 0., &speed(other, 0.98), 0.8, offset);
                    let wav = Zeroizing::new(encode_wav(&clip));
                    let start = Instant::now();
                    let matches = template.matches_wav(&wav);
                    report.time("phrase", start);
                    let start = Instant::now();
                    let ok = matches && verify_wake(&owner, &clip, &mut infer);
                    if matches {
                        report.time("wake_speaker", start);
                    }
                    report.record(if i == j { "wake" } else { "foreign_wake" }, ok);
                }
            }
        }
    }
    let digest = format!("{:x}", hash.finalize());
    println!("synthesis SHA-256 {digest}");
    report.finish();
    let reference = if holdout {
        "adec18de6500e772e09bd500c8914ec6f1146dd01b419c4d2c1b1074feaa12b8"
    } else {
        "c6458badf51d05b286722b3d0e8fee6d1cc116aec8553eab0f5a8448a9fd6a43"
    };
    if digest != reference {
        return Err("Synthesis differs from the reference. Do not compare rates.".into());
    }
    Ok(())
}
