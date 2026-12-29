//! Development-only interoperability run. See tests/compare_android.sh.
use goldy_voice::{
    Calibration, Embedding, Verdict, VoiceProfile, WakeTemplate, encode_wav, enroll,
    verify_command, verify_stop, verify_wake,
};
use goldy_voice::{
    CaptureState, SpeechSegmenter,
    policy::{LocalDecision, Phrases, Turn},
};
use std::{
    collections::BTreeMap,
    env,
    io::{BufReader, BufWriter, Read, Write},
    process::{ChildStdin, ChildStdout, Command, Stdio},
};

struct Oracle {
    input: BufWriter<ChildStdin>,
    output: BufReader<ChildStdout>,
}

impl Oracle {
    fn read<const N: usize>(&mut self) -> [u8; N] {
        let mut out = [0; N];
        self.output
            .read_exact(&mut out)
            .expect("JVM reference stopped responding");
        out
    }

    fn string(&mut self) -> String {
        let n = u16::from_be_bytes(self.read());
        let mut data = vec![0; usize::from(n)];
        self.output.read_exact(&mut data).unwrap();
        String::from_utf8(data).unwrap()
    }

    fn request(&mut self, op: u8, clips: &[&[i16]]) {
        self.input.write_all(&[op]).unwrap();
        for &pcm in clips {
            let wav = encode_wav(pcm);
            self.input
                .write_all(&(wav.len() as u32).to_be_bytes())
                .unwrap();
            self.input.write_all(&wav).unwrap();
        }
        self.input.flush().unwrap();
    }

    fn infer(&mut self, samples: &[f32]) -> Option<Embedding> {
        self.input.write_all(&[1]).unwrap();
        self.input
            .write_all(&(samples.len() as u32).to_be_bytes())
            .unwrap();
        for value in samples {
            self.input.write_all(&value.to_be_bytes()).unwrap();
        }
        self.input.flush().unwrap();
        Some(std::array::from_fn(|_| f32::from_be_bytes(self.read())))
    }

    fn profile(&mut self, reading: &[i16]) -> VoiceProfile {
        self.request(2, &[reading]);
        let stored = VoiceProfile::from_android(&self.string(), &self.string())
            .expect("Kotlin profile rejected");
        let local = enroll(reading, &mut |x| self.infer(x)).expect("Rust enrollment failed");
        assert!(
            stored
                .print
                .iter()
                .zip(local.print)
                .all(|(a, b)| (a - b).abs() < 0.00001)
        );
        assert!(
            stored
                .speakers
                .iter()
                .zip(local.speakers)
                .all(|(a, b)| (a - b).abs() < 0.00001)
        );
        stored
    }

    fn compare(&mut self, profile: &VoiceProfile, pcm: &[i16], group: &str) -> u8 {
        self.request(3, &[pcm]);
        let expected = self.read::<3>();
        let mut infer = |x: &[f32]| self.infer(x);
        let command = match verify_command(profile, pcm, true, &mut infer) {
            Verdict::CommandMatch => 1,
            Verdict::Overlap => 4,
            Verdict::Retry => 0,
            err => panic!("Unexpected gate verdict {err:?}"),
        };
        let wake = verify_wake(profile, pcm, &mut infer);
        let stop = verify_stop(profile, pcm, &mut infer);
        assert_eq!(
            [command, wake as u8, stop as u8],
            expected,
            "decision mismatch for {group}"
        );
        command
    }

    fn stream(
        &mut self,
        profile: &VoiceProfile,
        template: &WakeTemplate,
        stop: bool,
        input: &[i16],
        offset: usize,
    ) -> bool {
        let mut full = vec![0; 8000 + offset];
        full.extend_from_slice(input);
        full.resize(full.len() + 19200, 0);
        self.request(if stop { 7 } else { 6 }, &[&full]);
        let phrases = Phrases {
            wake: (!stop).then_some(template),
            stop: stop.then_some(template),
        };
        let mut stream = SpeechSegmenter::default();
        let mut offset = 0;
        let state = CaptureState {
            paired: true,
            wake_first: true,
            ..Default::default()
        };
        let mut clips = vec![];
        while offset < full.len() {
            let n = stream
                .remaining()
                .min(full.len() - offset)
                .min(73 + offset % 801);
            clips.extend(stream.push(
                &full[offset..offset + n],
                (offset / 16) as u64,
                state,
                &mut |p| phrases.isolated(p),
            ));
            offset += n;
        }
        let mut decisions = vec![];
        for clip in &clips {
            let n = u32::from_be_bytes(self.read()) as usize;
            assert_eq!(n, clip.pcm.len() * 2, "segment length mismatch");
            let mut bytes = vec![0; n];
            self.output.read_exact(&mut bytes).unwrap();
            assert!(bytes == encode_wav(&clip.pcm)[44..], "segment PCM differs");
            assert_eq!(clip.onset_ms, u64::from_be_bytes(self.read()));
            assert_eq!(clip.stop_only, self.read::<1>()[0] != 0);
            assert_eq!(clip.early_wake, self.read::<1>()[0] != 0);
            assert_eq!(clip.silent_frames, u32::from_be_bytes(self.read()) as usize);
            decisions.push(self.read::<1>()[0] != 0);
        }
        assert_eq!(u32::from_be_bytes(self.read()), 0, "missing segment");
        for (clip, matched) in clips.iter().zip(&decisions) {
            let decision = phrases.classify(
                clip,
                Turn::WakeFirst,
                profile,
                &mut |x| self.infer(x),
                || true,
            );
            let expected = if !matched {
                LocalDecision::Ignore
            } else if stop {
                LocalDecision::Pause
            } else {
                LocalDecision::Acknowledge
            };
            assert_eq!(decision, expected, "segmented local decision differs");
        }
        decisions.contains(&true)
    }

    fn template(&mut self, profile: &VoiceProfile, a: &[i16], b: &[i16]) -> Option<WakeTemplate> {
        self.request(4, &[a, b]);
        let encoded = self.string();
        let mut session = Calibration::default();
        let mut infer = |x: &[f32]| self.infer(x);
        let _ = session.add(a, profile, &mut infer);
        let local = session.add(b, profile, &mut infer).ok().flatten();
        assert_eq!(
            local.is_none(),
            encoded.is_empty(),
            "wake enrollment mismatch"
        );
        let local = local?;
        assert!(
            local.serialize() == encoded,
            "wake3 output differs from Kotlin"
        );
        WakeTemplate::parse(&encoded)
    }
}

fn phrase(voice: &str, text: &str) -> Vec<i16> {
    let output = Command::new("ffmpeg")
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
        .expect("ffmpeg with flite is required");
    assert!(output.status.success() && output.stdout.len() >= 3200);
    output
        .stdout
        .chunks_exact(2)
        .map(|b| i16::from_le_bytes([b[0], b[1]]))
        .collect()
}

fn mix(a: &[i16], gain: f64, b: &[i16], volume: f64, delay: usize) -> Vec<i16> {
    (0..a.len().max(delay + b.len()))
        .map(|i| {
            let first = f64::from(a.get(i).copied().unwrap_or(0));
            let next = f64::from(
                i.checked_sub(delay)
                    .and_then(|j| b.get(j))
                    .copied()
                    .unwrap_or(0),
            );
            (first * gain + next * volume + 0.5).floor() as i16
        })
        .collect()
}

fn main() {
    let mut child = Command::new("java")
        .arg(format!(
            "-Djava.io.tmpdir={}",
            env::var("GOLDY_VOICE_TMP").unwrap()
        ))
        .args([
            "-cp",
            &env::var("GOLDY_VOICE_CLASSPATH").unwrap(),
            "VoiceReference",
            &env::var("GOLDY_VOICE_MODEL").unwrap(),
        ])
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .spawn()
        .expect("JDK 17 is required");
    let mut oracle = Oracle {
        input: BufWriter::new(child.stdin.take().unwrap()),
        output: BufReader::new(child.stdout.take().unwrap()),
    };
    let voices = ["slt", "rms", "awb"];
    let commands: Vec<_> = voices
        .iter()
        .map(|voice| phrase(voice, "Point to Search"))
        .collect();
    let mut report = BTreeMap::new();
    let mut comparisons = 0;
    let mut pairs = 0;
    let mut wake_checks = 0;
    let mut wake_hits = 0;
    let (mut streamed, mut stop_pairs, mut stop_hits) = (0, 0, 0);
    for (i, voice) in voices.iter().enumerate() {
        let reading = phrase(
            voice,
            "My name is Goldy and I am learning to listen. Every morning we walk around the park together. The sun shines through the trees and the birds sing. In the evening we read a new book and plan for tomorrow.",
        );
        let profile = oracle.profile(&reading);
        let a = phrase(voice, "Hey, Goldy.");
        let b = phrase(voice, "Hey Gold E");
        let test = phrase(voice, "Hey Goldy");
        assert!(a != b && a != test && b != test);
        if let Some(template) = oracle.template(&profile, &a, &b) {
            pairs += 1;
            for offset in (0..1600).step_by(160) {
                let pcm = mix(&[], 0.0, &test, 1.0, offset);
                oracle.request(5, &[&pcm]);
                let expected = oracle.read::<1>()[0] != 0;
                let matched = template.matches(&pcm);
                assert_eq!(
                    matched, expected,
                    "template mismatch at sample offset {offset}"
                );
                if oracle.stream(&profile, &template, false, &test, offset) {
                    streamed += 1;
                } else {
                    println!(
                        "Wake missed by both implementations. Setting {voice}, sample offset {offset}."
                    );
                }
                wake_checks += 1;
                if matched {
                    wake_hits += 1;
                }
            }
        }
        let stop_a = phrase(voice, "Goldy, stop");
        let stop_b = phrase(voice, "Gold E stop");
        let stop = phrase(voice, "Goldy stop");
        if stop_a != stop_b
            && stop_a != stop
            && stop_b != stop
            && let Some(template) = oracle.template(&profile, &stop_a, &stop_b)
        {
            stop_pairs += 1;
            for offset in (0..1600).step_by(160) {
                if oracle.stream(&profile, &template, true, &stop, offset) {
                    stop_hits += 1;
                } else {
                    println!(
                        "Stop missed by both implementations. Setting {voice}, sample offset {offset}."
                    );
                }
            }
        }
        let own = &commands[i];
        let other = &commands[(i + 1) % voices.len()];
        let alternate = phrase(voice, "What time is it now");
        for (group, pcm) in [
            ("clean", own.clone()),
            ("alternate", alternate.clone()),
            ("other speaker", other.clone()),
            ("quiet", mix(own, 0.20, &[], 0.0, 0)),
            ("echo", mix(own, 1.0, own, 0.32, 1280)),
            (
                "speaker change",
                mix(&test, 1.0, other, 1.0, test.len() + 4800),
            ),
            ("overlap", mix(&alternate, 1.0, other, 1.0, 4800)),
            ("quiet overlap", mix(&alternate, 1.0, other, 0.5, 4800)),
            ("stop phrase", stop),
            ("wake phrase", test),
        ] {
            let code = oracle.compare(&profile, &pcm, group);
            let entry = report.entry(group).or_insert([0; 3]);
            entry[0] += i32::from(code == 1);
            entry[1] += i32::from(code == 4);
            entry[2] += 1;
            comparisons += 1;
        }
    }
    drop(oracle);
    assert!(child.wait().expect("JVM exit").success());
    assert!(
        pairs > 0 && stop_pairs > 0,
        "missing wake or stop parity checks"
    );
    println!(
        "Synthetic development settings. {} profiles compared, {pairs} pairs, {wake_checks} phrase comparisons ({wake_hits} shape hits).",
        voices.len()
    );
    println!(
        "Segmented wake {streamed}/{wake_checks}. Stop pairs {stop_pairs}/{}, segmented stop {stop_hits}/{}.",
        voices.len(),
        stop_pairs * 10
    );
    println!(
        "{comparisons} probes x 3 speaker checks compared with Kotlin. No actions were dispatched."
    );
    if env::var_os("GOLDY_VOICE_JNI").is_some() {
        println!("JNI verdicts also compared on every probe.");
    }
    for (name, [accepted, vetoed, total]) in report {
        println!("{name}: full command gate {accepted}/{total}, overlap vetoes {vetoed}");
    }
}
