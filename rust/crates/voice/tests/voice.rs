use goldy_voice::{
    Calibration, Clip, DIM, Embedding, TrialMode, Verdict, VoiceProfile, concurrent_speech,
    encode_wav, enroll, extract_voiceprint, parse_wav,
    policy::{LocalDecision, Phrases, Turn},
    rehearsal, rehearsal_while, similarity, verify_command, verify_stop, verify_wake,
};
use std::f64::consts::TAU;

fn stack(hz: f64, drift: f64) -> Vec<i16> {
    (0..16000)
        .map(|i| {
            let t = i as f64 / 16000.0;
            let phase = TAU * hz * t + drift * (TAU * 2.0 * t).sin();
            let sum = (1..=7)
                .map(|h| (phase * h as f64).sin() / (h as f64).sqrt())
                .sum::<f64>();
            (3400.0 * sum + 0.5).floor() as i16
        })
        .collect()
}

// Controlled score vectors for unit tests only. tests/compare_android.sh separately
// runs both implementations with real model embeddings from synthetic speech.
fn axis(i: usize) -> Embedding {
    let mut x = [0.0; DIM];
    x[i] = 1.0;
    x
}
fn one_voice() -> VoiceProfile {
    let signal = stack(157.0, 0.4).repeat(9);
    enroll(&signal, &mut |_| Some(axis(0))).unwrap()
}

#[test]
fn wav_rejects_modified_header_and_does_not_truncate() {
    let samples = [i16::MIN, i16::MAX, -1, 0, 1, 256];
    let wav = encode_wav(&samples);
    assert_eq!(parse_wav(&wav).unwrap(), samples);
    for i in 0..44 {
        let mut altered = wav.clone();
        altered[i] ^= 1;
        assert!(parse_wav(&altered).is_none(), "byte {i}");
    }
    for n in 0..wav.len() {
        assert!(parse_wav(&wav[..n]).is_none());
    }
    assert!(encode_wav(&[]).is_empty());
    assert!(encode_wav(&vec![0; 65 * 16000 + 1]).is_empty());
}

#[test]
fn legacy_twenty_band_reference_matches_the_kotlin_regression() {
    let signal: Vec<i16> = (0..32_000)
        .map(|i| {
            (10_000.0 * (TAU * i as f64 * 167.0 / 16_000.0).sin()
                + 3500.0 * (TAU * i as f64 * 575.0 / 16_000.0).cos()) as i16
        })
        .collect();
    let expected = [
        0.59903616,
        0.0029410685,
        0.08795363,
        0.03578568,
        1.6570688e-4,
        0.96585953,
        -0.0653084,
        -0.048534505,
        -0.070989884,
        -0.070934616,
        -0.07099464,
        -0.071010575,
        -0.07100853,
        -0.07101001,
        -0.07101606,
        -0.071013786,
        -0.07101116,
        -0.071003236,
        -0.071010515,
        -0.07101364,
    ];
    let actual = extract_voiceprint(&signal, 5).unwrap();
    for i in 0..20 {
        assert!((actual[i] - expected[i]).abs() < 0.00001, "band {i}");
    }
    assert!(similarity(&actual, &expected) > 0.999);
    let mut invalid = actual;
    invalid[6] = f32::NAN;
    assert_eq!(similarity(&actual, &invalid), 0.0);
    assert!(extract_voiceprint(&[0; 16000], 5).is_none());
    assert!(extract_voiceprint(&signal[..12000], 32).is_none());
}

#[test]
fn android_profile_roundtrip_rejects_mixed_or_truncated_prototypes() {
    let owner = one_voice();
    let (json, pair) = owner.to_android().unwrap();
    let decoded = VoiceProfile::from_android(&json, &pair).unwrap();
    assert_eq!(pair.len(), 2048);
    assert_eq!(decoded.speakers, owner.speakers);
    assert!(similarity(&owner.print, &decoded.print) > 0.999);
    assert!(VoiceProfile::from_android(&json, &pair[..2044]).is_none());
    assert!(VoiceProfile::from_android("[]", &pair).is_none());
    assert!(VoiceProfile::from_android(&json, &"A".repeat(2048)).is_none());
    assert!(VoiceProfile::from_android(&json, &"-".repeat(2048)).is_none());
    let mut mixed = decoded;
    mixed.speakers[DIM..].copy_from_slice(&axis(1));
    assert!(mixed.to_android().is_none());
}

#[test]
fn neither_a_wake_nor_a_stop_can_override_the_command_model() {
    let owner = one_voice();
    let signal = stack(157.0, 0.4);
    assert!(verify_wake(&owner, &signal, &mut |_| Some(axis(0))));
    assert!(verify_stop(&owner, &signal, &mut |_| None));
    assert!(!verify_wake(&owner, &signal, &mut |_| None));
    assert_eq!(
        verify_command(&owner, &signal, true, &mut |_| None),
        Verdict::Unavailable
    );
    assert_eq!(
        verify_command(&owner, &signal, true, &mut |_| Some(axis(1))),
        Verdict::Retry
    );
}

#[test]
fn octave_and_room_reflections_are_not_a_second_voice() {
    let a = stack(125.0, 0.0);
    let octave = stack(250.0, 0.0);
    let together: Vec<i16> = a.iter().zip(octave).map(|(x, y)| x + y).collect();
    assert!(!concurrent_speech(&a));
    assert!(!concurrent_speech(&together));
    assert!(!concurrent_speech(
        &[stack(113.0, 0.0), vec![0; 9600], stack(201.0, 0.0)].concat()
    ));
    let speaker = stack(157.0, 5.0);
    for lag in [720, 1331, 1920] {
        let echo: Vec<_> = speaker
            .iter()
            .enumerate()
            .map(|(i, &s)| {
                let reflection = if i >= lag {
                    0.4 * f64::from(speaker[i - lag])
                } else {
                    0.0
                };
                ((f64::from(s) + reflection) * 0.7 + 0.5).floor() as i16
            })
            .collect();
        assert!(!concurrent_speech(&echo), "lag {lag}");
    }
}

#[test]
fn persistent_independent_pitches_veto_an_otherwise_accepted_sample() {
    let a = stack(127.0, 0.45);
    let b = stack(193.0, -0.6);
    let combined: Vec<_> = a.iter().zip(b).map(|(x, y)| x + y).collect();
    assert!(concurrent_speech(&combined));
    assert!(concurrent_speech(
        &combined.iter().map(|s| s / 4).collect::<Vec<_>>()
    ));
    let mut owner = one_voice();
    // Isolate the overlap veto, forcing the acoustic and embedding stages to pass.
    owner.print = extract_voiceprint(&combined, 5).unwrap();
    assert_eq!(
        verify_command(&owner, &combined, false, &mut |_| Some(axis(0))),
        Verdict::CommandMatch
    );
    assert_eq!(
        verify_command(&owner, &combined, true, &mut |_| Some(axis(0))),
        Verdict::Overlap
    );
    let mut wav = encode_wav(&combined);
    assert_eq!(
        rehearsal(&mut wav, TrialMode::default(), Some(&owner), &mut |_| Some(
            axis(0)
        )),
        Verdict::Overlap
    );
    assert!(wav.iter().all(|&x| x == 0));
}

#[test]
fn private_coach_never_calls_a_model_without_a_profile_or_valid_pair() {
    let owner = one_voice();
    let mut wav = encode_wav(&stack(157.0, 0.4));
    let mut forbidden = |_: &[f32]| panic!("No inference for unusable sample");
    assert_eq!(
        rehearsal(&mut wav, TrialMode::default(), None, &mut forbidden),
        Verdict::SetUpVoice
    );
    assert!(wav.iter().all(|&x| x == 0));
    for pattern in ["", "wake1.xyz", "wake2.invalid", "wake3.invalid"] {
        let mut take = encode_wav(&stack(157.0, 0.4));
        assert_eq!(
            rehearsal(
                &mut take,
                TrialMode::Wake(pattern),
                Some(&owner),
                &mut forbidden
            ),
            Verdict::SetUpWake
        );
        assert!(take.iter().all(|&x| x == 0));
    }
    assert!(
        Calibration::default()
            .add(&[0; 8000], &owner, &mut forbidden)
            .is_err()
    );
}

#[test]
fn local_signal_hints_and_invalid_takes_are_wiped() {
    let owner = one_voice();
    for (signal, reason) in [
        (vec![0; 16000], Verdict::Silent),
        (vec![270; 16000], Verdict::Quiet),
        (vec![i16::MIN; 16000], Verdict::Clipped),
        (vec![1300; 16000], Verdict::Noisy),
        (vec![3000; 3000], Verdict::Short),
        (vec![3000; 144001], Verdict::Interrupted),
    ] {
        let mut wav = encode_wav(&signal);
        let result = rehearsal(&mut wav, TrialMode::default(), Some(&owner), &mut |_| None);
        assert_eq!(result, reason);
        assert!(wav.iter().all(|&s| s == 0));
        assert!(!result.message().is_empty());
    }
}

#[test]
fn cancellation_during_inference_suppresses_a_result_and_erases_audio() {
    let owner = one_voice();
    let mut wav = encode_wav(&stack(157.0, 0.4));
    let current = std::cell::Cell::new(true);
    let r = rehearsal_while(
        &mut wav,
        TrialMode::default(),
        Some(&owner),
        &mut |_| {
            current.set(false);
            Some(axis(0))
        },
        || current.get(),
    );
    assert_eq!(r, Verdict::Interrupted);
    assert!(wav.iter().all(|&s| s == 0));
}

#[test]
fn waiting_early_and_stop_only_clips_cannot_request_a_command_check() {
    let owner = one_voice();
    let local = Phrases {
        wake: None,
        stop: None,
    };
    let mut clip = Clip {
        pcm: stack(157.0, 0.4),
        onset_ms: 100,
        stop_only: false,
        early_wake: false,
        silent_frames: 8,
    };
    let mut forbidden = |_: &[f32]| panic!("should be local");
    assert_eq!(
        local.classify(&clip, Turn::WakeFirst, &owner, &mut forbidden, || true),
        LocalDecision::Ignore
    );
    assert_eq!(
        local.classify(&clip, Turn::FollowUp, &owner, &mut forbidden, || false),
        LocalDecision::Ignore
    );
    assert_eq!(
        local.classify(&clip, Turn::FollowUp, &owner, &mut forbidden, || true),
        LocalDecision::VerifyCommand
    );
    clip.early_wake = true;
    assert_eq!(
        local.classify(&clip, Turn::Standard, &owner, &mut forbidden, || true),
        LocalDecision::Ignore
    );
    clip.early_wake = false;
    clip.stop_only = true;
    assert_eq!(
        local.classify(&clip, Turn::Dictation, &owner, &mut forbidden, || true),
        LocalDecision::Ignore
    );
}

#[test]
fn ten_thousand_damaged_recorder_inputs_fail_without_inference_or_retention() {
    let owner = one_voice();
    let valid = encode_wav(&[391; 600]);
    let mut seed = 0x1234_abcd_u32;
    for i in 0..10_000 {
        seed = seed.wrapping_mul(1664525).wrapping_add(1013904223);
        let mut take = valid.clone();
        take[(seed % 44) as usize] ^= (seed >> 8) as u8 | 1;
        if i % 3 == 0 {
            take.truncate((seed as usize >> 16) % take.len());
        }
        if i % 7 == 0 {
            take.push((seed >> 16) as u8);
        }
        assert_eq!(
            rehearsal(
                &mut take,
                TrialMode::default(),
                Some(&owner),
                &mut |_| panic!("malformed input")
            ),
            Verdict::Interrupted,
            "case {i}"
        );
        assert!(take.iter().all(|&s| s == 0));
    }
}
