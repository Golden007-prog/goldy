//! Offline hypotheses only. This program has no user input, actions, or upload path.
use goldy_inference::Encoder;
use goldy_voice::{
    Calibration, CaptureState, Clip, Embedding, RATE, SpeechSegmenter, Verdict, VoiceProfile,
    WakeTemplate, concurrent_speech, enroll,
    policy::{LocalDecision, Phrases, Turn},
    verify_command, verify_stop,
};
use sha2::{Digest, Sha256};
use std::{collections::BTreeMap, f64::consts::TAU, process::Command, time::Instant};
use zeroize::Zeroizing;

type Audio = Zeroizing<Vec<i16>>;
struct Cohort {
    voices: [(&'static str, &'static str); 2],
    reading: &'static str,
    pauses: [&'static str; 3],
    commands: [(&'static str, &'static str); 6],
}

// Committed settings are separate from the earlier SpeakerReplay.java scenarios.
// The two rates of the same kal voice never appear in separate cohorts.
const DEVELOPMENT: Cohort = Cohort {
    voices: [("slt", "0.968"), ("rms", "1.032")],
    reading: "A lighthouse stands beside the harbour. Each morning the keeper inspects the windows and cleans the bright lamp before watching fishing boats return with the tide.",
    pauses: [
        "Goldy, please stop.",
        "Gold E please stop.",
        "Goldy please stop.",
    ],
    commands: [
        ("Show my weekend reading list", "Open maps"),
        ("Find the blue pencil", "Select a book"),
        ("Move down to the last chapter", "Go back"),
        ("Which bus goes to the train station", "Look at this"),
        ("Change the title to rainy day", "Choose the red one"),
        ("How much sunlight do seedlings need", "Move up"),
    ],
};
const COMPARISON: Cohort = Cohort {
    voices: [("awb", "1.018"), ("kal16", "0.982")],
    reading: "Along the mountain path we found a wooden bridge. A small river rushed beneath our feet while distant bells rang across the deep valley below. We followed the marked path home before sunset.",
    pauses: [
        "Please stop, Goldy.",
        "Please stop Gold E.",
        "Please stop Goldy.",
    ],
    commands: [
        ("When does the library close today", "Choose music"),
        ("Explain why the moon changes shape", "Open notes"),
        ("How many minutes are in three days", "Try again"),
        ("Circle the words at the top of the page", "Show the first"),
        ("Add a short note about the museum", "Go home"),
        ("Turn on the larger pointer", "Pick another"),
    ],
};

fn synth((voice, rate): (&str, &str), text: &str) -> Audio {
    let source = format!("flite=text='{text}':voice={voice},aresample=16000,atempo={rate}");
    let raw = Command::new("ffmpeg")
        .args([
            "-v", "error", "-nostdin", "-f", "lavfi", "-i", &source, "-ac", "1", "-ar", "16000",
            "-f", "s16le", "-",
        ])
        .output()
        .expect("FFmpeg with Flite");
    assert!(raw.status.success() && raw.stdout.len() >= 3200 && raw.stdout.len().is_multiple_of(2));
    let bytes = Zeroizing::new(raw.stdout);
    Zeroizing::new(
        bytes
            .chunks_exact(2)
            .map(|b| i16::from_le_bytes([b[0], b[1]]))
            .collect(),
    )
}

struct Set {
    reading: Audio,
    stop: [Audio; 3],
    prompts: Vec<(Audio, Audio)>,
}
impl Set {
    fn render(c: &Cohort, i: usize) -> Self {
        let make = |text| synth(c.voices[i], text);
        let stop = c.pauses.map(make);
        assert!(
            stop[0] != stop[1] && stop[0] != stop[2] && stop[1] != stop[2],
            "Stop takes must differ"
        );
        Self {
            reading: make(c.reading),
            stop,
            prompts: c
                .commands
                .iter()
                .map(|&(a, b)| (make(a), make(b)))
                .collect(),
        }
    }
}

fn scale(samples: &[i16], gain: f64) -> Audio {
    Zeroizing::new(
        samples
            .iter()
            .map(|&v| (f64::from(v) * gain).round() as i16)
            .collect(),
    )
}
fn mix(a: &[i16], b: &[i16], lag: usize, gain: f64) -> Audio {
    // Accommodate either tail, preserving the whole command and the competing speaker.
    let mut out = Zeroizing::new(vec![0i16; a.len().max(lag + b.len())]);
    out[..a.len()].copy_from_slice(a);
    for (x, &v) in out[lag..].iter_mut().zip(b) {
        *x = (f64::from(*x) + gain * f64::from(v)).round() as i16;
    }
    out
}

// Descriptive check only. Durations are computed independently on the two
// known source tracks, never on the candidate path. Count jointly active
// 20 ms blocks using the same energy convention as the command window finder.
fn jointly_active_ms(a: &[i16], b: &[i16], lag: usize, gain: f64) -> usize {
    fn energy(frame: &[i16]) -> f64 {
        frame.iter().map(|&x| f64::from(x).powi(2)).sum::<f64>() / 320.0
    }
    let cut = |samples: &[i16]| {
        let peak = samples.chunks_exact(320).map(energy).fold(0.0, f64::max);
        (160.0 * 160.0_f64).max(peak * 0.0036)
    };
    let other = scale(b, gain);
    let (first, second) = (cut(a), cut(&other));
    a.get(lag..)
        .unwrap_or_default()
        .chunks_exact(320)
        .zip(other.chunks_exact(320))
        .filter(|(x, y)| energy(x) > first && energy(y) > second)
        .count()
        * 20
}

// Complement the original pitch veto with a second, pre-emphasized view.
// Keep the original peak. Only the original signal may enter the owner gate.
fn extra_veto(pcm: &[i16]) -> bool {
    let peak = |s: &[i16]| f64::from(s.iter().map(|x| x.unsigned_abs()).max().unwrap_or(0));
    let filtered = Zeroizing::new(
        pcm.windows(2)
            .map(|w| ((f64::from(w[1]) - 0.97 * f64::from(w[0])) * 0.5).round() as i16)
            .collect::<Vec<_>>(),
    );
    let top = peak(&filtered);
    top > 0.0 && concurrent_speech(&scale(&filtered, peak(pcm) / top))
}

#[derive(Default)]
struct Report {
    rows: BTreeMap<&'static str, (u32, u32, u32)>,
    digest: Sha256,
    cost: Vec<u128>,
}
impl Report {
    fn capture(&mut self, tag: &str, x: &[i16]) {
        self.digest.update(tag.as_bytes());
        self.digest.update((x.len() as u64).to_le_bytes());
        for chunk in x.chunks(256) {
            let raw = Zeroizing::new(
                chunk
                    .iter()
                    .flat_map(|v| v.to_le_bytes())
                    .collect::<Vec<_>>(),
            );
            self.digest.update(raw.as_slice());
        }
    }
    fn record(&mut self, tag: &'static str, baseline: bool, experiment: bool) {
        let event = self.rows.entry(tag).or_default();
        event.0 += 1;
        event.1 += u32::from(baseline);
        event.2 += u32::from(experiment);
    }
    fn command(
        &mut self,
        tag: &'static str,
        x: &[i16],
        owner: &VoiceProfile,
        infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
    ) {
        self.capture(tag, x);
        let baseline = verify_command(owner, x, true, infer) == Verdict::CommandMatch;
        let experiment = baseline && {
            let start = Instant::now();
            let veto = extra_veto(x);
            self.cost.push(start.elapsed().as_micros());
            !veto
        };
        self.record(tag, baseline, experiment);
    }
    fn finish(mut self) -> String {
        let digest = format!("{:x}", self.digest.finalize());
        println!("Probe SHA256 {digest}");
        for (tag, (n, base, experiment)) in &self.rows {
            println!("{tag:<25} baseline {base}/{n}  experiment {experiment}/{n}");
        }
        self.cost.sort_unstable();
        for p in [50, 95, 100] {
            let n = self.cost.len();
            if n > 0 {
                println!(
                    "Additional veto cost on original accepts n={n} p{p} {} us",
                    self.cost[(n * p).div_ceil(100) - 1]
                );
            }
        }
        digest
    }
}

fn segmented(x: &[i16], phase: usize, patterns: &Phrases<'_>) -> Option<Clip> {
    let mut stream = SpeechSegmenter::default();
    let start = RATE / 2 + phase;
    let mut data = Zeroizing::new(vec![0; start + x.len() + RATE * 2]);
    data[start..start + x.len()].copy_from_slice(x);
    let flags = CaptureState {
        wake_first: true,
        paired: true,
        ..Default::default()
    };
    let mut i = 0;
    let mut result = None;
    while i < data.len() {
        let n = (data.len() - i).min(stream.remaining()).min(17 + i % 691);
        for clip in stream.push(&data[i..i + n], (i / 16) as u64, flags, &mut |v| {
            patterns.isolated(v)
        }) {
            // Multiple phrases do not count as an isolated stop.
            if result.is_some() {
                return None;
            }
            result = Some(clip);
        }
        i += n;
    }
    result
}

fn check_stop(
    report: &mut Report,
    tag: &'static str,
    x: &[i16],
    phase: usize,
    stop: &WakeTemplate,
    owner: &VoiceProfile,
    infer: &mut impl FnMut(&[f32]) -> Option<Embedding>,
) {
    report.capture(tag, x);
    report.digest.update((phase as u64).to_le_bytes());
    let phrases = Phrases {
        wake: None,
        stop: Some(stop),
    };
    let Some(clip) = segmented(x, phase, &phrases) else {
        report.record(tag, false, false);
        return;
    };
    let original = phrases.classify(&clip, Turn::WakeFirst, owner, infer, || true);
    assert!(matches!(
        original,
        LocalDecision::Pause | LocalDecision::Ignore
    ));
    let accepted = original == LocalDecision::Pause;
    // One half-hop shifts only the pattern phase. Preserve the complete original
    // signal. Verify both the original stop speaker and the shifted clip's gates.
    let mut rescue = false;
    if !accepted && clip.pcm.len() <= 80_000 - 128 && !stop.matches(&clip.pcm) {
        let mut shifted = Clip {
            pcm: vec![0; 128],
            stop_only: true,
            early_wake: false,
            onset_ms: clip.onset_ms,
            silent_frames: clip.silent_frames,
        };
        shifted.pcm.extend_from_slice(&clip.pcm);
        rescue = phrases.classify(&shifted, Turn::WakeFirst, owner, infer, || true)
            == LocalDecision::Pause
            && verify_stop(owner, &clip.pcm, infer);
        assert_eq!(
            phrases.classify(
                &shifted,
                Turn::WakeFirst,
                owner,
                &mut |_| panic!("cancelled"),
                || false
            ),
            LocalDecision::Ignore
        );
    }
    report.record(tag, accepted, accepted || rescue);
}

fn main() -> Result<(), String> {
    let choice = std::env::args().nth(1).unwrap_or_default();
    let c = match choice.as_str() {
        "development" => DEVELOPMENT,
        "comparison" => COMPARISON,
        _ => return Err("Choose development or comparison.".into()),
    };
    println!("New Flite settings {choice}: {:?}", c.voices);
    let mut encoder = Encoder::new()?;
    let mut infer = |x: &[f32]| Some(encoder.encode(x).expect("Valid input must encode."));
    let rendered = [Set::render(&c, 0), Set::render(&c, 1)];
    let mut report = Report::default();
    let mut overlap: BTreeMap<&str, Vec<usize>> = BTreeMap::new();
    for (i, here) in rendered.iter().enumerate() {
        let other = &rendered[1 - i];
        report.capture("reading", &here.reading);
        let profile = enroll(&here.reading, &mut infer);
        report.record("enrolled", profile.is_some(), profile.is_some());
        let Some(owner) = profile else { continue };
        for (j, (x, _)) in here.prompts.iter().enumerate() {
            let y = &other.prompts[j].1;
            let mut probe = |kind, pcm: &[i16]| report.command(kind, pcm, &owner, &mut infer);
            probe("clean", x);
            probe("quiet 20%", &scale(x, 0.2));
            probe("faint 12%", &scale(x, 0.12));
            probe("echo 59 ms", &mix(x, x, 59 * 16, 0.36));
            let fan = Zeroizing::new(
                (0..x.len())
                    .map(|t| (195. * (TAU * 119. * t as f64 / RATE as f64).sin()) as i16)
                    .collect::<Vec<_>>(),
            );
            probe("fan 119 Hz", &mix(x, &fan, 0, 1.0));
            probe("foreign", y);
            probe("handoff", &mix(x, y, x.len() + 330 * 16, 1.0));
            for ms in [79, 283, 531] {
                for (kind, gain) in [("equal overlay", 1.0), ("quieter overlay", 0.5)] {
                    overlap
                        .entry(kind)
                        .or_default()
                        .push(jointly_active_ms(x, y, 16 * ms, gain));
                    probe(kind, &mix(x, y, 16 * ms, gain));
                }
            }
            overlap
                .entry("owner speaks second")
                .or_default()
                .push(jointly_active_ms(y, x, 16 * 79, 1.0));
            probe("owner speaks second", &mix(y, x, 16 * 79, 1.0));
        }
        for sample in &here.stop {
            report.capture("stop source", sample);
        }
        let mut calibration = Calibration::default();
        let pair = match calibration.add(&here.stop[0], &owner, &mut infer) {
            Ok(None) => calibration
                .add(&here.stop[1], &owner, &mut infer)
                .ok()
                .flatten(),
            _ => None,
        };
        report.record("setup stop", pair.is_some(), pair.is_some());
        let Some(stop) = pair else { continue };
        for ms in (0..100).step_by(7) {
            let mut trial = |tag, x: &[i16]| {
                check_stop(&mut report, tag, x, ms * 16, &stop, &owner, &mut infer)
            };
            trial("stop normal", &here.stop[2]);
            trial("stop quiet 20%", &scale(&here.stop[2], 0.20));
            trial("stop foreign", &other.stop[2]);
            trial("wrong words as stop", &here.prompts[ms % 6].0);
            trial(
                "appended as stop",
                &mix(
                    &here.stop[2],
                    &here.prompts[ms % 6].1,
                    here.stop[2].len(),
                    1.,
                ),
            );
        }
    }
    for (kind, mut durations) in overlap {
        durations.sort_unstable();
        let n = durations.len();
        println!(
            "{kind} jointly active ms n={n} min={} median={} max={}",
            durations[0],
            durations[(n - 1) / 2],
            durations[n - 1]
        );
    }
    let counts = report.rows.get("enrolled").copied().unwrap_or_default();
    let setup = report.rows.get("setup stop").copied().unwrap_or_default();
    let digest = report.finish();
    if counts.1 != 2 || setup.1 != 2 {
        return Err("Incomplete enrollment or Stop setup. Do not compare incomplete rates.".into());
    }
    let expected = if choice == "development" {
        "f8264eb07da6b403e8353fc08df643218582516a5f37b53cd4738b172e88f74e"
    } else {
        "2c344750547ea20f6776a5c45d3c39c2e80f2e7326ad8ba08b2897bc0457e086"
    };
    if digest != expected {
        return Err(
            "Different synthetic inputs. Do not compare decisions with the recorded run.".into(),
        );
    }
    Ok(())
}
