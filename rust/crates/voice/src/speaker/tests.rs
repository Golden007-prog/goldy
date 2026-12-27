use super::*;

fn direction(score: f32) -> Embedding {
    let mut out = [0.0; DIM];
    out[0] = score;
    out[1] = (1.0 - score * score).sqrt();
    out
}

fn pair() -> [f32; DIM * 2] {
    let mut p = [0.0; DIM * 2];
    p[0] = 1.0;
    p[DIM] = 1.0;
    p
}

fn pulse(frames: usize) -> Vec<i16> {
    (0..frames * FRAME)
        .map(|i| if i % 91 < 46 { 8000 } else { -8000 })
        .collect()
}

#[test]
fn enrollment_requires_three_compatible_long_and_five_short_windows() {
    let clip = [vec![0; 1600], pulse(540), vec![0; 1600]].concat();
    let mut sizes = Vec::new();
    let profile = enroll(&clip, &mut |x| {
        sizes.push(x.len() / FRAME);
        assert!(x.iter().all(|v| v.abs() <= 1.0));
        assert!(x.iter().any(|v| v.abs() == 1.0));
        Some(direction(1.0))
    })
    .unwrap();
    assert_eq!(sizes, [165, 165, 165, 85, 85, 85, 85, 85]);
    assert_eq!(profile.speakers, pair());
    let mut count = 0;
    assert!(
        enroll(&clip, &mut |_| {
            count += 1;
            Some(direction(if count == 4 { 0.0 } else { 1.0 }))
        })
        .is_none()
    );
    assert_eq!(count, 4);
    assert!(enroll(&pulse(399), &mut |_| panic!("too short")).is_none());
}

#[test]
fn a_perfect_wake_cannot_hide_a_weaker_request_or_the_reverse() {
    let joined = [pulse(50), vec![0; 9600], pulse(30)].concat();
    for (first, second, expected) in [(0.574, 1.0, vec![32]), (1.0, 0.574, vec![32, 52])] {
        let mut sizes = Vec::new();
        let r = command_profile(&pair(), &joined, &mut |x| {
            sizes.push(x.len() / FRAME);
            Some(direction(if sizes.len() == 1 { first } else { second }))
        });
        assert_eq!(r, Err(Verdict::Retry));
        assert_eq!(sizes, expected);
    }
    let mut calls = 0;
    let result = command_profile(&pair(), &joined, &mut |_| {
        calls += 1;
        let mut v = direction(0.625);
        if calls == 2 {
            v[1] *= -1.0;
        }
        Some(v)
    });
    assert_eq!(calls, 2);
    assert_eq!(result, Err(Verdict::Retry));
}

#[test]
fn no_bridging_a_short_fragment_or_skipping_the_tail() {
    for (a, b) in [(68, 12), (12, 68)] {
        let clip = [pulse(a), vec![0; 9600], pulse(b)].concat();
        assert_eq!(
            command_profile(&pair(), &clip, &mut |_| panic!("fragment")),
            Err(Verdict::Retry)
        );
    }
    let mut n = 0;
    let result = command_profile(&pair(), &pulse(201), &mut |_| {
        n += 1;
        Some(direction(if n < 3 { 1.0 } else { 0.0 }))
    });
    assert_eq!(result, Err(Verdict::Retry));
    assert_eq!(n, 3);
}

#[test]
fn prototype_is_chosen_by_duration_before_inference() {
    let mut p = pair();
    p[DIM..].copy_from_slice(&direction(0.5));
    for n in [85, 86] {
        assert_eq!(
            command_profile(&p, &pulse(n), &mut |_| Some(direction(1.0))).is_ok(),
            n == 85
        );
        assert_eq!(
            command_profile(&p, &pulse(n), &mut |_| Some(direction(0.5))).is_ok(),
            n == 86
        );
    }
}

#[test]
fn only_valid_borderline_wakes_retry_and_never_a_command() {
    let x = [vec![0; 3200], pulse(50), vec![0; 3200]].concat();
    for (initial, expected, accepted) in [
        (Some(0.345), 2, true),
        (Some(0.08), 1, false),
        (None, 1, false),
        (Some(f32::NAN), 1, false),
    ] {
        let mut n = 0;
        let result = wake_embedding(&pair(), &x, 0.0, &mut |_| {
            n += 1;
            if n == 1 {
                initial.map(direction)
            } else {
                Some(direction(0.385))
            }
        });
        assert_eq!(n, expected);
        assert_eq!(result.is_ok(), accepted);
    }
    let mut n = 0;
    assert_eq!(
        command_profile(&pair(), &x, &mut |_| {
            n += 1;
            Some(direction(0.57))
        }),
        Err(Verdict::Retry)
    );
    assert_eq!(n, 1);
}

#[test]
fn malformed_profiles_and_embeddings_cannot_pass() {
    for value in [0.0, f32::NAN, f32::INFINITY] {
        assert!(unit(&[value; DIM]).is_none());
        let mut bad = pair();
        bad[DIM] = value;
        assert!(!valid_pair(&bad));
    }
    assert_eq!(
        command_profile(&pair(), &pulse(55), &mut |_| None),
        Err(Verdict::Unavailable)
    );
    assert_eq!(
        command_profile(&pair(), &pulse(55), &mut |_| Some([f32::NAN; DIM])),
        Err(Verdict::Unavailable)
    );
}
