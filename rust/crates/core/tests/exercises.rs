use goldy_core::{dispatch_json, exercises::*};
use serde_json::{Value, json};
use std::collections::HashSet;

fn run(id: usize, commands: &[&str]) -> Frame {
    play(
        id,
        &commands
            .iter()
            .map(|s| String::from(*s))
            .collect::<Vec<_>>(),
    )
    .unwrap()
}

#[test]
fn each_pair_has_two_real_steps_and_a_distinct_local_output() {
    assert_eq!(TOTAL, 62370);
    let left = [
        "Hey Goldy, point to Search",
        "A little left",
        "Tap that",
        "Create draft",
    ]
    .map(String::from);
    let right = [
        "Point to Search",
        "The first one",
        "A little right",
        "Tap that",
        "Create draft",
    ]
    .map(String::from);
    let mut unique = HashSet::new();
    let mut drafts = HashSet::new();
    let mut labels = HashSet::new();
    let mut kinds = HashSet::new();
    let mut sizes = [0usize; 14];
    let mut seen = 0;
    for offset in (0..TOTAL).step_by(12) {
        let page = browse("", None, offset, 12);
        assert_eq!(page.total, TOTAL);
        for card in page.items {
            seen += 1;
            assert_eq!(card.id, seen);
            assert_ne!(card.left, card.right);
            sizes[card.group] += 1;
            let mut pair = [card.left.clone(), card.right.clone()];
            pair.sort();
            assert!(unique.insert(pair));
            labels.insert(card.left.clone());
            labels.insert(card.right.clone());
            kinds.insert(card.kind.clone());
            let l = play(card.id, &left).unwrap();
            let r = play(card.id, &right).unwrap();
            assert_eq!(l.card, card);
            assert_eq!(l.effects, 2);
            assert_eq!(r.effects, 2);
            assert!(!l.left_detail.is_empty() && !l.right_detail.is_empty());
            assert!(l.output.contains(&card.left) && l.output.contains(&card.right));
            assert!(r.output.contains(&card.left) && r.output.contains(&card.right));
            assert_ne!(l.output, r.output);
            assert!(drafts.insert(l.output));
        }
    }
    assert_eq!(seen, TOTAL);
    assert_eq!(unique.len(), TOTAL);
    assert_eq!(drafts.len(), TOTAL);
    assert_eq!(labels.len(), 1260);
    assert_eq!(kinds.len(), 14);
    assert_eq!(&sizes[..7], &[7140; 7]);
    assert_eq!(&sizes[7..], &[1770; 7]);
    println!("{seen} unique pairs and local drafts. Both choices executed. {sizes:?}");
}
#[test]
fn search_pagination_and_input_bounds() {
    for group in 0..14 {
        let page = browse("", Some(group), 0, 12);
        assert_eq!(page.total, if group < 7 { 7140 } else { 1770 });
        assert!(page.items.iter().all(|c| c.group == group));
        let a = browse(&page.items[0].left, Some(group), 0, 12);
        assert!(a.items.contains(&page.items[0]));
    }
    assert_eq!(
        browse("fractions decimal numbers", None, 0, 1).items[0].id,
        1
    );
    assert_eq!(browse("#62370", None, 0, 1).items[0].id, TOTAL);
    assert_eq!(browse("#62370", Some(0), 0, 1).total, 0);
    assert_eq!(browse("", None, TOTAL - 1, 12).items.len(), 1);
    assert!(browse("", None, usize::MAX, 12).items.is_empty());
    assert_eq!(browse("", None, 0, usize::MAX).items.len(), 12);
    assert_eq!(browse("absent label xyz", None, 0, 1).total, 0);
    for id in [0, TOTAL + 1, usize::MAX] {
        assert!(play(id, &[]).is_none());
    }
    assert!(play(7, &vec![String::new(); 49]).is_none());
}
#[test]
fn correction_and_handoff_have_no_late_effects() {
    let seq = [
        "Hey Goldy, point to Search",
        "A little left",
        "Tap that",
        "I’ll take over",
        "Goldy stop",
    ];
    for id in [1, 7141, 49981, 55000, TOTAL] {
        assert!(run(id, &seq[..1]).choosing);
        let aimed = run(id, &seq[..2]);
        assert_eq!(aimed.target, Some(0));
        assert_eq!(aimed.effects, 0);
        let open = run(id, &seq[..3]);
        assert_eq!(open.opened, Some(0));
        assert_eq!(open.effects, 1);
        let paused = run(id, &seq[..4]);
        assert!(paused.paused && paused.target.is_none());
        let stopped = run(id, &seq);
        assert!(stopped.stopped && stopped.output.is_empty());
        assert_eq!(
            run(
                id,
                &[seq.as_slice(), &["Resume", "The first one", "Tap that"]].concat()
            ),
            stopped
        );
        for rejected in [
            "Expire",
            "Don't tap that",
            "Tap Pay",
            "Tap it then send",
            "A little left",
            "I’ll take over",
            "123456",
        ] {
            let x = run(id, &["The first one", rejected, "Tap that", "Create draft"]);
            assert!(
                x.output.is_empty() && x.opened.is_none() && x.effects == 0,
                "{rejected}"
            );
        }
        assert_eq!(
            run(id, &["The first one", "Tap that", "Tap that"]).effects,
            1
        );
        assert!(
            run(id, &["The first one", "Tap that", "Create draft", "Undo"])
                .output
                .is_empty()
        );
    }
}
#[test]
fn local_protocol_never_accepts_live_authority_or_returns_free_text() {
    let request =
        |req: Value| serde_json::from_str::<Value>(&dispatch_json(&req.to_string())).unwrap();
    let page = request(json!({"op":"exercises","query":"#62370"}));
    assert_eq!(page["result"]["available"], TOTAL);
    assert_eq!(page["result"]["items"][0]["id"], TOTAL);
    for req in [
        json!({"op":"exercises","group":14}),
        json!({"op":"exercise","id":1,"verified":true}),
        json!({"op":"exercise","id":0}),
        json!({"op":"exercises","limit":13}),
    ] {
        assert_eq!(request(req)["ok"], false);
    }
    let s = request(json!({"op":"exercise_step","text":"Type alice private text 123456"}));
    assert!(!s.to_string().contains("alice"));
    assert_eq!(canonical("একটু বামে"), "A little left");
    assert_eq!(canonical("थोड़ा दाएं"), "A little right");
    assert_eq!(canonical("I’ll take over"), "I’ll take over");
}

#[test]
fn opening_from_home_accepts_only_a_whole_local_navigation_command() {
    for (s, id) in [
        ("Hey Goldy, explore tasks", 0),
        ("Try task 1", 1),
        ("Open exercise #62370", 62370),
        ("अभ्यास १२", 12),
        ("অনুশীলন ৭", 7),
    ] {
        assert_eq!(destination(s), Some(id), "{s}");
    }
    for s in [
        "Do not open task 2",
        "Open task 0",
        "Try task 62371",
        "Try task 002",
        "Type try task 3",
        "Try task 3 and tap it",
        "Tap Pay",
        "Goldy stop",
        "try task 4\nstop",
    ] {
        assert!(destination(s).is_none(), "{s}");
    }
}
