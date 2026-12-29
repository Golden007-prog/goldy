use goldy_voice::{
    COOLDOWN_MS, CaptureState, Clip, FRAME, SpeechSegmenter,
    policy::{Backlog, Waiting},
    upload_samples,
};

fn word(frames: usize, gain: i16) -> Vec<i16> {
    (0..frames * FRAME)
        .map(|i| gain + 81 * ((i / FRAME) % 3) as i16)
        .collect()
}
fn silence(frames: usize) -> Vec<i16> {
    vec![0; frames * FRAME]
}

fn feed(signal: &[i16], chunk: usize, state: CaptureState, matched: bool) -> Vec<Clip> {
    let mut clips = vec![];
    let mut stream = SpeechSegmenter::default();
    let mut offset = 0;
    for data in signal.chunks(chunk) {
        clips.extend(stream.push(data, offset / 16, state, &mut |_| matched));
        offset += data.len() as u64;
    }
    clips
}

fn paired() -> CaptureState {
    CaptureState {
        paired: true,
        ..Default::default()
    }
}

#[test]
fn pre_roll_and_short_reads_are_chunk_independent() {
    let audio = [silence(200), word(8, 1500), silence(18)].concat();
    let expected = [silence(5), word(8, 1500), silence(9)].concat();
    for chunk in [1, 7, 71, 259, 320, 1599, 1600, 1601, 2048, audio.len()] {
        let clips = feed(&audio, chunk, CaptureState::default(), false);
        assert_eq!(clips.len(), 1);
        assert!(clips[0].pcm == expected, "chunk {chunk}");
        assert!((19999..=20000).contains(&clips[0].onset_ms));
        assert!(!clips[0].stop_only);
        assert_eq!(clips[0].silent_frames, 9);
    }
}

#[test]
fn new_turn_drops_waiting_history_and_partial_samples() {
    let state = CaptureState {
        in_turn: true,
        ..paired()
    };
    for partial in [0, 1, 501, FRAME - 1] {
        let mut vad = SpeechSegmenter::default();
        let waiting = vec![59; FRAME * 7 + partial];
        assert!(vad.push(&waiting, 0, paired(), &mut |_| false).is_empty());
        vad.change_context();
        assert_eq!(vad.remaining(), FRAME);
        let request = [word(8, 1700), silence(9)].concat();
        let clips = vad.push(&request, 950, state, &mut |_| false);
        assert_eq!(clips.len(), 1);
        assert!(clips[0].pcm == request);
        assert_eq!(clips[0].onset_ms, 950);
        assert!(!clips[0].stop_only);
    }
}

#[test]
fn voiced_partial_frame_at_a_boundary_cannot_seed_a_command() {
    let mut vad = SpeechSegmenter::default();
    assert!(
        vad.push(&[1700; 385], 0, paired(), &mut |_| false)
            .is_empty()
    );
    vad.change_context();
    let tail = [word(7, 1800), silence(10)].concat();
    let clips = vad.push(&tail, 25, paired(), &mut |_| false);
    assert_eq!(clips.len(), 1);
    assert!(clips[0].stop_only);
    assert!(clips[0].pcm.iter().all(|x| *x != 1700));
}

#[test]
fn a_turn_change_cannot_convert_the_tail_of_active_speech_to_a_new_request() {
    let mut vad = SpeechSegmenter::default();
    assert!(
        vad.push(&word(5, 1300), 0, paired(), &mut |_| false)
            .is_empty()
    );
    vad.change_context();
    let rest = [word(6, 1300), silence(10), word(7, 1700), silence(10)].concat();
    let clips = vad.push(&rest, 500, paired(), &mut |_| false);
    assert_eq!(clips.len(), 2);
    assert!(clips[0].stop_only);
    assert!(!clips[1].stop_only);
    assert!(clips[1].pcm.iter().all(|s| *s == 0 || *s >= 1700));
}

#[test]
fn early_check_uses_only_an_isolated_match_and_full_pause_after_a_miss() {
    for (state, quiet) in [
        (paired(), 4),
        (
            CaptureState {
                wake_first: true,
                ..paired()
            },
            2,
        ),
        (
            CaptureState {
                wake_first: true,
                relaxed: true,
                ..paired()
            },
            4,
        ),
    ] {
        let mut stream = SpeechSegmenter::default();
        let mut calls = 0;
        let audio = [word(8, 1450), silence(quiet)].concat();
        let clips = stream.push(&audio, 0, state, &mut |take| {
            assert!(take == audio);
            calls += 1;
            true
        });
        assert_eq!(calls, 1);
        assert_eq!(clips.len(), 1);
        assert_eq!(clips[0].silent_frames, quiet);
        assert!(clips[0].early_wake);
        let full = [audio, word(4, 800), silence(11)].concat();
        let clips = feed(&full, 137, state, false);
        assert_eq!(clips.len(), 1);
        assert!(!clips[0].early_wake);
        assert_eq!(clips[0].silent_frames, if state.relaxed { 11 } else { 9 });
    }
}

#[test]
fn a_follow_up_cannot_be_cut_short_by_an_early_match() {
    let state = CaptureState {
        wake_first: true,
        in_turn: true,
        ..paired()
    };
    let audio = [word(9, 1450), silence(8), word(7, 1500), silence(9)].concat();
    let clips = SpeechSegmenter::default().push(&audio, 0, state, &mut |_| {
        panic!("early check while in a turn")
    });
    assert_eq!(clips.len(), 1);
    assert!(clips[0].pcm == audio);
}

#[test]
fn offsets_within_the_same_100ms_frame_never_duplicate_audio() {
    for offset in (0..FRAME).step_by(40) {
        let mut audio = vec![0; 8000 + offset];
        audio.extend(word(7, 3000));
        audio.extend(silence(12));
        let baseline = feed(&audio, FRAME, paired(), false);
        let jitter = feed(&audio, 79 + offset % 313, paired(), false);
        assert_eq!(baseline.len(), 1);
        assert_eq!(jitter.len(), 1);
        assert!(jitter[0].pcm == baseline[0].pcm);
        assert_eq!(jitter[0].pcm.iter().filter(|&&s| s != 0).count(), FRAME * 7);
    }
}

#[test]
fn quiet_words_after_a_fan_and_a_long_pause_can_finish() {
    let state = CaptureState {
        relaxed: true,
        ..Default::default()
    };
    let mut audio = Vec::new();
    for i in 0..300 {
        audio.extend(vec![340 + i % 5 * 6; FRAME]);
    }
    audio.extend(silence(10));
    audio.extend(word(4, 172));
    audio.extend(silence(10));
    audio.extend(word(7, 800));
    audio.extend(silence(11));
    let clips = feed(&audio, 51, state, false);
    assert_eq!(clips.len(), 1);
    assert!(!clips[0].stop_only);
    assert_eq!(clips[0].silent_frames, 11);
}

#[test]
fn manual_capture_and_echo_guard_drop_partial_history() {
    assert_eq!(COOLDOWN_MS, 420);
    let normal = CaptureState::default();
    assert!(normal.after_playback(2419, 2000).cooling);
    assert!(!normal.after_playback(2420, 2000).cooling);
    let mut s = SpeechSegmenter::default();
    let mut never = |_: &[i16]| false;
    s.push(&[4444; 800], 0, normal, &mut never);
    s.push(
        &[4444; 800],
        50,
        CaptureState {
            muted: true,
            ..normal
        },
        &mut never,
    );
    assert_eq!(s.remaining(), FRAME);
    s.push(&[1234; FRAME], 100, normal, &mut never);
    s.push(
        &[2000; FRAME],
        200,
        normal.after_playback(200, 100),
        &mut never,
    );
    let clips = s.push(
        &[word(4, 600), silence(6)].concat(),
        300,
        normal,
        &mut never,
    );
    assert_eq!(clips.len(), 1);
    assert_eq!(clips[0].onset_ms, 300);
    assert!(clips[0].pcm.iter().all(|&x| x < 1000));
}

#[test]
fn any_playback_in_a_frame_makes_the_result_stop_only() {
    let mut s = SpeechSegmenter::default();
    let mut never = |_: &[i16]| false;
    s.push(
        &[1100; 400],
        0,
        CaptureState {
            playing: true,
            ..paired()
        },
        &mut never,
    );
    s.push(
        &[1100; 1200],
        25,
        CaptureState {
            cooling: true,
            ..paired()
        },
        &mut never,
    );
    let clips = s.push(
        &[word(3, 1150), silence(6)].concat(),
        100,
        paired(),
        &mut never,
    );
    assert_eq!(clips.len(), 1);
    assert!(clips[0].stop_only);
    assert!(!clips[0].early_wake);
}

#[test]
fn truncation_blocks_both_the_clip_and_its_continuation() {
    let audio = [word(140, 600), silence(10), word(4, 800), silence(8)].concat();
    let clips = feed(&audio, 133, CaptureState::default(), false);
    assert_eq!(
        clips.iter().map(|c| c.stop_only).collect::<Vec<_>>(),
        [true, true, false]
    );
    assert_eq!(clips[0].pcm.len(), 130 * FRAME);
    assert!(feed(&[word(1, 3000), silence(20)].concat(), 999, paired(), true).is_empty());
}

#[test]
fn trim_only_contiguous_verified_tail_with_300ms_left() {
    let mut signal = [word(4, 800), silence(9)].concat();
    for frames in [0, 1, 3, 12, usize::MAX] {
        assert_eq!(upload_samples(&signal, frames).len(), signal.len());
    }
    assert_eq!(upload_samples(&signal, 9).len(), 7 * FRAME);
    signal[7 * FRAME..8 * FRAME].fill(200);
    assert_eq!(upload_samples(&signal, 9).len(), 11 * FRAME);
    signal.push(0);
    assert_eq!(upload_samples(&signal, 9).len(), signal.len());
}

#[test]
fn queue_keeps_two_and_preserves_stops_during_backpressure() {
    let item = |time: u64, stop| Waiting {
        clip: Clip {
            pcm: vec![7; FRAME],
            onset_ms: 0,
            stop_only: stop,
            early_wake: false,
            silent_frames: 0,
        },
        context: time,
        ended_ms: time,
    };
    let mut q = Backlog::default();
    q.push(item(100, true));
    q.push(item(200, false));
    q.push(item(300, true));
    q.push(item(400, false));
    assert_eq!(q.pop(3600).unwrap().context, 100);
    assert_eq!(q.pop(3700).unwrap().context, 300);
    q.push(item(4000, false));
    assert!(q.pop(7501).is_none());
    q.push(item(8000, false));
    assert!(q.pop(7999).is_none());
    q.push(item(9000, true));
    q.clear();
    assert!(q.pop(9001).is_none());
}
