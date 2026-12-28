//! Deterministic non-speech guardrails. The score vectors deliberately isolate
//! window, overlap and cancellation policy from the optional real encoder replay.
use goldy_voice::{
    DIM, Embedding, RATE, TrialMode, Verdict, VoiceProfile, concurrent_speech, encode_wav, enroll,
    extract_voiceprint, rehearsal_while, verify_command,
};
use std::{cell::Cell, f64::consts::TAU};

fn voiced_ms(ms: usize, hz: f64, phase: f64, amplitude: f64) -> Vec<i16> {
    (0..ms * RATE / 1000)
        .map(|n| {
            let t = n as f64 / RATE as f64;
            let angle = TAU * hz * t + phase + 0.32 * (TAU * 1.7 * t).sin();
            let total = (1..=7)
                .map(|i| (angle * f64::from(i)).sin() / f64::from(i).sqrt())
                .sum::<f64>();
            (amplitude * total).round() as i16
        })
        .collect()
}

fn vector(owner_score: f32, side: f32) -> Embedding {
    let mut embedding = [0.0; DIM];
    embedding[0] = owner_score;
    embedding[1] = side * (1.0 - owner_score * owner_score).sqrt();
    embedding
}
fn owner() -> VoiceProfile {
    // Separate synthetic reading and probes, never the same take.
    enroll(&voiced_ms(9000, 137.0, 0.0, 3100.0), &mut |_| {
        Some(vector(1.0, 1.0))
    })
    .unwrap()
}

#[test]
fn owner_like_beginning_cannot_cover_a_late_handoff_beyond_the_acoustic_print() {
    let profile = owner();
    let intro = voiced_ms(5700, 137.0, 0.7, 3200.0);
    let mut command = intro.clone();
    command.extend(vec![0; RATE * 2 / 5]);
    command.extend(voiced_ms(870, 221.0, 1.1, 2350.0));
    assert_eq!(
        extract_voiceprint(&intro, 5),
        extract_voiceprint(&command, 5)
    );

    let mut count = 0;
    let result = verify_command(&profile, &command, true, &mut |samples| {
        count += 1;
        // Only the appended phrase is short. A decision made from the first
        // 160 acoustic frames or the best embedding would miss this change.
        let tail = samples.len() < RATE;
        Some(vector(if tail { 0.0 } else { 1.0 }, 1.0))
    });
    assert_eq!(count, 5);
    assert_eq!(result, Verdict::Retry);
}

#[test]
fn each_window_and_each_transition_matters_even_with_three_strong_matches() {
    let profile = owner();
    let signal = voiced_ms(6800, 137.0, 0.27, 2600.);
    let check = |vectors: [Embedding; 4]| {
        let mut n = 0;
        let verdict = verify_command(&profile, &signal, true, &mut |_| {
            let v = vectors[n];
            n += 1;
            Some(v)
        });
        (verdict, n)
    };
    let perfect = vector(1.0, 1.0);
    let mut samples = [perfect; 4];
    assert_eq!(check(samples), (Verdict::CommandMatch, 4));
    for position in 0..4 {
        samples[position] = vector(0.574, 1.);
        assert_eq!(check(samples), (Verdict::Retry, position + 1));
        samples[position] = perfect;
    }
    // Both individual embeddings clear the owner floor but disagree with each other.
    let a = vector(0.65, 1.);
    let b = vector(0.65, -1.);
    assert_eq!(check([perfect, a, a, perfect]), (Verdict::CommandMatch, 4));
    assert_eq!(check([perfect, a, b, perfect]), (Verdict::Retry, 3));
}

#[test]
fn cancellation_after_a_matching_prefix_stops_inference_and_erases_the_whole_take() {
    let profile = owner();
    let signal = voiced_ms(6800, 137.0, 1.23, 3200.);
    for interrupt_after in 2..=4 {
        let n = Cell::new(0);
        let mut wav = encode_wav(&signal);
        let result = rehearsal_while(
            &mut wav,
            TrialMode::default(),
            Some(&profile),
            &mut |_| {
                n.set(n.get() + 1);
                Some(vector(1., 1.))
            },
            || n.get() < interrupt_after,
        );
        assert_eq!(result, Verdict::Interrupted);
        assert_eq!(n.get(), interrupt_after);
        assert!(wav.iter().all(|&v| v == 0));
    }
}

#[test]
fn later_secondary_track_cannot_use_a_strong_owner_prefix_or_frame_alignment() {
    let profile = owner();
    let primary = voiced_ms(1900, 137.0, 0.5, 3050.);
    let second = voiced_ms(630, 227.0, 0.95, 2400.);
    for gain in [1.0, 0.25] {
        let base: Vec<i16> = primary
            .iter()
            .map(|v| (f64::from(*v) * gain).round() as i16)
            .collect();
        assert!(!concurrent_speech(&base));
        assert_eq!(
            verify_command(&profile, &base, true, &mut |_| Some(vector(1., 1.))),
            Verdict::CommandMatch
        );
        for offset_ms in [0, 9, 37, 58, 99] {
            let mut mix = base.clone();
            let start = (1120 + offset_ms) * RATE / 1000;
            for (target, added) in mix[start..].iter_mut().zip(&second) {
                *target += (f64::from(*added) * gain).round() as i16;
            }
            assert!(
                concurrent_speech(&mix),
                "missed persistent track at {offset_ms} ms, gain {gain}"
            );
            let result = verify_command(&profile, &mix, true, &mut |_| Some(vector(1., 1.)));
            assert!(matches!(result, Verdict::Retry | Verdict::Overlap));
        }
    }
}

#[test]
fn a_partial_final_read_cannot_count_as_the_eight_second_enrollment_minimum() {
    let reading = voiced_ms(8000, 137., 0.65, 2800.);
    assert!(
        enroll(&reading[..reading.len() - 1], &mut |_| panic!(
            "truncated enrollment"
        ))
        .is_none()
    );
    let mut windows = 0;
    assert!(
        enroll(&reading, &mut |_| {
            windows += 1;
            Some(vector(1., 1.))
        })
        .is_some()
    );
    assert_eq!(windows, 8);
}

#[test]
fn even_a_recognized_stop_cannot_open_a_command_or_survive_interruption() {
    use goldy_voice::{
        Calibration, Clip,
        policy::{LocalDecision, Phrases, Turn},
    };
    // Non-speech resonances with separate synthetic durations for each take.
    let sample = |length: usize| {
        let mut pcm = vec![0; 6400];
        let bands = [339., 1050., 609., 1790., 730., 1630.];
        for (index, f) in bands.into_iter().enumerate() {
            for i in 0..length {
                let angle = TAU * (i + length * index) as f64 / RATE as f64;
                let envelope = 0.16 + 0.84 * (TAU * 0.5 * i as f64 / length as f64).sin();
                pcm.push(
                    ((2800. * (166. * angle).sin()
                        + 7200. * (f * angle).sin()
                        + 2500. * ((f + 133.) * angle).cos())
                        * envelope) as i16,
                );
            }
        }
        pcm.extend(vec![0; 5600]);
        pcm
    };
    let mut profile = owner();
    let mut calibrate = Calibration::default();
    let mut speaker = |_: &[f32]| Some(vector(1., 1.));
    assert!(
        calibrate
            .add(&sample(2475), &profile, &mut speaker)
            .unwrap()
            .is_none()
    );
    let paired = calibrate
        .add(&sample(2685), &profile, &mut speaker)
        .unwrap()
        .unwrap();
    let clip = Clip {
        pcm: sample(2583),
        onset_ms: 3500,
        stop_only: true,
        early_wake: false,
        silent_frames: 6,
    };
    assert!(paired.matches(&clip.pcm));
    // Force an incompatible acoustic print to exercise the independent Stop
    // encoder fallback. No ordinary command can pass the mismatching print.
    let probe = extract_voiceprint(&clip.pcm, 5).unwrap();
    profile.print[0] = if probe[0] < 0.65 { 1.20 } else { 0.25 };
    assert!(profile.valid());
    let phrases = Phrases {
        wake: None,
        stop: Some(&paired),
    };
    for turn in [
        Turn::WakeFirst,
        Turn::Standard,
        Turn::FollowUp,
        Turn::Camera,
        Turn::Call,
        Turn::Dictation,
    ] {
        assert_eq!(
            phrases.classify(&clip, turn, &profile, &mut speaker, || true),
            LocalDecision::Pause
        );
        assert_eq!(
            phrases.classify(&clip, turn, &profile, &mut |_| Some(vector(0., 1.)), || {
                true
            }),
            LocalDecision::Ignore
        );
        let active = Cell::new(true);
        assert_eq!(
            phrases.classify(
                &clip,
                turn,
                &profile,
                &mut |_| {
                    active.set(false);
                    Some(vector(1., 1.))
                },
                || active.get()
            ),
            LocalDecision::Ignore
        );
        assert!(!active.get());
    }
    assert_eq!(
        verify_command(&profile, &clip.pcm, true, &mut |_| panic!("acoustic gate")),
        Verdict::Retry
    );
}
