use super::*;
use std::f64::consts::{PI, TAU};

// Same deterministic non-speech resonances as commonTest/SyntheticVoice.kt.
const TONES: [i32; 6] = [360, 1190, 560, 1880, 720, 1510];

fn tone(tones: &[i32], duration: usize, leading: usize, gap: usize, gain: f64) -> Vec<i16> {
    let mut out = vec![0; leading + duration * tones.len() + gap + 5000];
    for i in 0..duration * tones.len() {
        let t = TAU * i as f64 / 16000.0;
        let envelope = 0.14 + 0.86 * (PI * (i % duration) as f64 / duration as f64).sin();
        let f = tones[i / duration] as f64;
        let v =
            2000.0 * (173.0 * t).sin() + 8100.0 * (f * t).sin() + 3400.0 * ((f + 118.0) * t).sin();
        let start = if i < duration * (tones.len() / 2) {
            leading
        } else {
            leading + gap
        };
        out[start + i] = (v * envelope * gain) as i16;
    }
    out
}

fn phrase(duration: usize) -> Vec<i16> {
    tone(&TONES, duration, 8000, 0, 1.0)
}

fn pattern(version: u8) -> WakeTemplate {
    let first = Witness::new(shape(&phrase(2560), version != 1).unwrap());
    let second = (version != 1).then(|| Witness::new(shape(&phrase(2750), true).unwrap()));
    WakeTemplate {
        first,
        second,
        smooth: version == 3,
    }
}

#[test]
fn saved_formats_are_byte_compatible_with_kotlin() {
    // String lengths, JVM String.hashCode and checksums from Kotlin's encode/parse
    // round-trip on the same two synthetic takes. No biometric samples are stored.
    for (version, length, hash) in [
        (1, 1723, 1754434372_i32),
        (2, 3553, 2055032865),
        (3, 3553, -692847454),
    ] {
        let encoded = pattern(version).serialize();
        assert_eq!(encoded.len(), length);
        assert_eq!(
            encoded
                .bytes()
                .fold(0_i32, |h, x| h.wrapping_mul(31).wrapping_add(x.into())),
            hash
        );
        assert_eq!(encoded.split('.').nth(2), Some("f15b08b3"));
        if version > 1 {
            assert!(encoded.ends_with(".667a4b53"));
        }
        let loaded = WakeTemplate::parse(&encoded).unwrap();
        assert_eq!(loaded.serialize(), encoded);
        assert_eq!(loaded.is_paired(), version != 1);
        assert!(loaded.matches(&phrase(2560)));
        assert!(loaded.matches_wav(&crate::encode_wav(&phrase(2560))));
        assert!(loaded.conflicts(&pattern(3)));
    }
}

#[test]
fn tempo_and_alignment_decisions_match_kotlin() {
    for version in [1, 2, 3] {
        let stored = pattern(version);
        for offset in (0..1600).step_by(80) {
            assert!(
                stored.matches(&tone(&TONES, 2560, 8000 + offset, 0, 1.0)),
                "version {version}, offset {offset}"
            );
        }
        let outcomes: String = (1600..=3600)
            .step_by(80)
            .map(|d| if stored.matches(&phrase(d)) { '1' } else { '0' })
            .collect();
        assert_eq!(
            outcomes,
            if version == 1 {
                "00011111111111111111111111"
            } else {
                "01111111111111111111111111"
            }
        );
    }
}

#[test]
fn reject_wrong_words_appended_speech_and_conflicting_stop_patterns() {
    let mut other = TONES;
    other.reverse();
    let stop = WakeTemplate {
        first: Witness::new(shape(&tone(&other, 2560, 8000, 0, 1.0), true).unwrap()),
        second: Some(Witness::new(
            shape(&tone(&other, 2750, 8000, 0, 1.0), true).unwrap(),
        )),
        smooth: true,
    };
    let wake = pattern(3);
    assert!(!wake.conflicts(&stop));
    assert!(!stop.matches(&phrase(2560)));
    assert!(!wake.matches(&tone(&other, 2560, 8000, 0, 1.0)));
    let extra = [TONES.as_slice(), &[310, 1170]].concat();
    assert!(!wake.matches(&tone(&extra, 2560, 8000, 0, 1.0)));
    assert!(wake.matches(&tone(&TONES, 2560, 8000, 3200, 1.0)));
    assert_eq!(
        wake.check(&tone(&TONES, 2560, 8000, 10000, 1.0)),
        Err(Verdict::Split)
    );
}

#[test]
fn signal_diagnostics_use_the_whole_take() {
    let wake = pattern(3);
    for (gain, issue) in [
        (0.0, Verdict::Silent),
        (0.04, Verdict::Quiet),
        (10.0, Verdict::Clipped),
    ] {
        assert_eq!(wake.check(&tone(&TONES, 2560, 8000, 0, gain)), Err(issue));
    }
    for (signal, issue) in [
        (vec![], Verdict::Interrupted),
        (vec![1000; 16000], Verdict::Noisy),
        (phrase(440), Verdict::Short),
        (phrase(7000), Verdict::Long),
        (tone(&[560; 6], 2560, 8000, 0, 1.0), Verdict::Unclear),
    ] {
        assert_eq!(wake.check(&signal), Err(issue));
    }
}

#[test]
fn invalid_and_inconsistent_pairs_cannot_be_loaded() {
    let stored = pattern(3).serialize();
    for invalid in [
        stored[..stored.len() - 1].to_string(),
        format!("{stored}."),
        stored.replace("wake3", "wake4"),
        stored.replace("f15b08b3", "f15b08b4"),
        stored.replace("wake3.", "wake3.="),
        "a".repeat(10000),
        format!(
            "wake3.{}.{}",
            pattern(3).first.encode(),
            Witness::new(
                shape(
                    &tone(&[1880, 1520, 300, 860, 1320, 520], 2560, 8000, 0, 1.0),
                    true
                )
                .unwrap()
            )
            .encode()
        ),
    ] {
        assert!(WakeTemplate::parse(&invalid).is_none());
    }
}

#[test]
fn calibration_can_replace_a_hesitant_first_take() {
    let wrong = tone(&[1880, 1520, 300, 860, 1320, 520], 2560, 8000, 0, 1.0);
    let mut session = Calibration::default();
    assert!(
        session
            .add_verified(Witness::new(shape(&wrong, true).unwrap()))
            .unwrap()
            .is_none()
    );
    assert_eq!(
        session.add_verified(pattern(3).first).err(),
        Some(Verdict::Phrase)
    );
    let saved = session
        .add_verified(pattern(3).second.unwrap())
        .unwrap()
        .unwrap();
    assert_eq!(saved.serialize(), pattern(3).serialize());
    assert!(session.first.is_none() && session.second.is_none());
}
