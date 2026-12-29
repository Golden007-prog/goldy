use goldy_cursor::{
    workshop::{Offer, Preferences, Topic, Workshop, compare},
    *,
};
use serde_json::{Value, json};

fn script(list: &[&str]) -> Vec<String> {
    list.iter().map(|s| (*s).to_string()).collect()
}

#[test]
fn replay_matches_the_kotlin_practice_contract() {
    let commands = script(&[
        "Show the cursor",
        "Point to Search",
        "The second one",
        "No, the one above",
        "What does this do?",
        "Tap it",
        "Type photosynthesis",
        "Replace it with plant respiration",
        "Scroll down a little",
        "Show me the second result",
        "Open that result",
        "I’ll take over",
        "Goldy stop",
    ]);
    let scenes = simulate(&commands);
    let effects = scenes.iter().map(|s| s.effects).collect::<Vec<_>>();
    assert_eq!(effects, vec![0, 0, 0, 0, 0, 1, 2, 3, 4, 4, 5, 5, 0]);
    assert_eq!(scenes[0].target, Some(PracticeTarget::Center));
    assert!(scenes[1].choosing);
    assert_eq!(scenes[2].target, Some(PracticeTarget::Notes));
    assert_eq!(scenes[3].target, Some(PracticeTarget::Library));
    assert_eq!(scenes[5].field, Some(PracticeTarget::Library));
    assert_eq!(scenes[6].draft, "photosynthesis");
    assert_eq!(scenes[7].draft, "plant respiration");
    assert_eq!(scenes[8].page, 1);
    assert_eq!(scenes[10].opened.as_deref(), Some("Compare day and night"));
    assert!(scenes[11].paused);
    assert_eq!(scenes[11].draft, "plant respiration");
    assert!(scenes[12].paused);
    assert!(scenes[12].draft.is_empty());
}

#[test]
fn independent_fixture_script_has_verified_effect_counts_and_exact_target() {
    let commands = script(&[
        "Show the cursor",
        "Point to Search",
        "The second one",
        "No, the one above",
        "What does this do?",
        "Tap it",
        "Type photosynthesis",
        "Replace it with plant respiration",
        "Search now",
        "Scroll down a little",
        "Show me the second result",
        "Open that result",
        "I’ll take over",
        "Goldy stop",
        "tap search",
    ]);
    let frames = replay(&commands, Mode::Direct);
    assert_eq!(frames.len(), 14, "a stop terminates the replay");
    assert_eq!(frames[1].choices, vec![(540, 514), (540, 746)]);
    assert_eq!(frames[2].tip, Some((540, 746)));
    assert_eq!(frames[3].tip, Some((540, 514)));
    assert_eq!(frames[4].effects, 0);
    assert_eq!(frames[5].chosen_search, Some(1));
    assert_eq!(frames[5].scene, Scene::Editor);
    assert_eq!(frames[6].draft_length, 14);
    assert_eq!(frames[7].draft_length, 17);
    assert_eq!(frames[7].scene, Scene::Editor);
    assert_eq!(frames[8].first_row, Some(1));
    assert_eq!(frames[9].first_row, Some(6));
    assert_eq!(frames[10].target, Some(Label::Result));
    assert_eq!(frames[11].scene, Scene::Detail);
    assert_eq!(frames[11].opened, Some(7));
    let effects: Vec<_> = frames.iter().map(|r| r.effects).collect();
    assert_eq!(effects, [0, 0, 0, 0, 0, 1, 2, 3, 4, 5, 5, 6, 6, 6]);
    for index in [5, 6, 7, 8, 9, 11] {
        assert_eq!(frames[index].feedback.status, Status::Confirmed);
    }
    for index in [12, 13] {
        assert_eq!(frames[index].tip, None);
    }
    for mode in [Mode::Guide, Mode::Off] {
        assert!(replay(&commands, mode).iter().all(|r| r.effects == 0));
    }
}

#[test]
fn lesson_rejects_replays_time_travel_and_cross_account_delivery() {
    let mut p = Practice::new("me");
    assert!(p.step("me", 1, "Point to Search", 10).choosing);
    assert!(p.waiting("me", 11));
    assert!(!p.waiting("other", 11));
    p.step("me", 2, "২", 110);
    assert_eq!(p.step("me", 3, "tap it", 120).effects, 1);
    assert_eq!(p.step("me", 3, "tap it", 130).effects, 1);
    assert!(p.step("me", 4, "type demo", 15_120).draft.is_empty());
    assert!(p.step("other", 5, "point to search", 15_121).paused);
    assert!(!p.step("me", 6, "point to search", 15_130).choosing);
    let mut fresh = Practice::new("me");
    fresh.step("me", 1, "point to search", 20);
    assert!(fresh.step("me", 2, "second", 19).paused);
}

#[test]
fn lesson_undo_redo_and_local_only_data() {
    let lessons = simulate(&script(&[
        "point to search",
        "দ্বিতীয়টা দেখাও",
        "tap it",
        "type Hello",
        "type OTP ১২৩৪৫৬",
        "append world",
        "undo my last edit",
        "redo",
        "wait",
        "type anything",
        "resume",
        "tap it",
        "Goldy stop",
    ]));
    assert_eq!(lessons[4].draft, "Hello");
    assert_eq!(lessons[5].draft, "Hello world");
    assert_eq!(lessons[6].draft, "Hello");
    assert_eq!(lessons[7].draft, "Hello world");
    assert_eq!(lessons[8].effects, lessons[11].effects);
    assert!(lessons[12].draft.is_empty());
    assert!(!serde_json::to_string(&lessons).unwrap().contains("১২৩৪৫৬"));
}

#[test]
fn local_json_replay_has_no_click_permission_or_identity_options() {
    let payload =
        json!({"op":"replay","commands":["show cursor","point to Search","first","tap that"]});
    let frames: Value = serde_json::from_str(&handle_json(&payload.to_string())).unwrap();
    assert!(frames["ok"].as_bool().unwrap());
    assert_eq!(frames["result"][3]["effects"], 0);
    let mut malicious = payload;
    malicious["accessibility_connected"] = json!(true);
    let denied: Value = serde_json::from_str(&handle_json(&malicious.to_string())).unwrap();
    assert_eq!(denied["ok"], false);
}

#[test]
fn workshop_lessons_accept_only_the_visible_step_and_end_cleanly() {
    for topic in Topic::ALL {
        let mut w = Workshop::new(topic);
        for _ in 0..12 {
            let board = w.board();
            assert_eq!(w.request("tap send"), board);
            assert_eq!(w.request("OTP ১২৩৪"), board);
            assert_eq!(w.request("allow microphone"), board);
            if let Some(next) = board.next {
                if board.preview.is_some() {
                    w.request("apply");
                } else {
                    let moved = w.request(next);
                    assert_eq!(moved, w.request(next), "a replay must not apply a draft");
                }
            } else {
                break;
            }
        }
        assert_eq!(w.board().step, topic.steps().len());
        w.switch(topic);
        assert_eq!(w.board(), Workshop::new(topic).board());
    }
}

#[test]
fn work_sort_messages_and_language_revisions_keep_drafts_unsent() {
    let mut w = Workshop::default();
    w.request("Find the attachment button");
    let preview = w.request("Write a sample reply");
    assert!(preview.draft.is_empty());
    assert_eq!(w.request("Apply").draft, "I’ll arrive at six.");
    let state = w.request("Change to seven");
    assert_eq!(state.draft, "I’ll arrive at seven.");
    w.request("Make it warmer");
    let next = w.request("Apply");
    assert!(next.draft.contains("Looking forward"));
    assert_eq!(w.request("Undo").draft, state.draft);
    assert_eq!(w.request("Redo").draft, next.draft);
    w.switch(Topic::Work);
    assert_eq!(
        w.request("Sort by attendance").attendance.unwrap()[0],
        ("Tuesday", 23)
    );
    w.request("Make a bar chart");
    assert_eq!(
        w.request("Keep the title and shorten the rest")
            .preview
            .as_deref(),
        Some("Attendance\nTuesday led with 23 people.")
    );
    w.switch(Topic::Reading);
    w.request("Select the sentence");
    w.request("Explain the sentence");
    w.request("Bengali");
    assert!(
        w.request("Draft a study note")
            .preview
            .unwrap()
            .contains("জল")
    );
    assert!(w.request("Hindi").preview.is_none());
    assert!(w.request("Apply").draft.is_empty());
    assert!(
        w.request("Draft a study note")
            .preview
            .unwrap()
            .contains("पानी")
    );
    assert!(w.request("Goldy stop").stopped);
    assert!(w.request("Apply").draft.is_empty());
}

#[test]
fn price_comparison_includes_delivery_and_reports_tradeoffs() {
    let mut shopping = Workshop::new(Topic::Shopping);
    shopping.request("Show delivery fees");
    assert_eq!(
        shopping
            .request("Compare delivered prices")
            .comparison
            .as_deref(),
        Some("Bookshop saves ₹20 but takes 20 minutes longer.")
    );
    assert!(shopping.request("Draft a reminder").preview.is_some());
    shopping.preferences(Preferences {
        prefer_quick: true,
        ..Default::default()
    });
    assert!(shopping.board().preview.is_none());
    assert_eq!(
        shopping.board().comparison.as_deref(),
        Some("Market saves 20 minutes but costs ₹20 more.")
    );
    shopping.switch(Topic::Travel);
    shopping.request("Show another route");
    assert_eq!(
        shopping.request("Compare routes").comparison.as_deref(),
        Some("Express bus saves 15 minutes but costs ₹25 more.")
    );
    let sample = Offer::new("A", 0, 4, 1).unwrap();
    assert_eq!(
        compare(&sample, &sample, false),
        "Same cost and time. Choose either."
    );
    assert!(Offer::new("A", 100_000, 0, 1).is_none());
    assert!(Offer::new("A", 1, 1, 0).is_none());
}

#[test]
fn lateral_movement_changes_selection_without_reusing_a_stale_target() {
    let scenes = simulate(&script(&[
        "Hey Goldy, point to Search",
        "A little left",
        "Tap that",
        "A little right",
        "A little right",
        "Tap that",
        "I'll take over",
        "Goldy stop",
    ]));
    assert!(scenes[0].choosing);
    assert_eq!(scenes[1].target, Some(PracticeTarget::Library));
    assert_eq!(scenes[1].effects, 0);
    assert_eq!(scenes[2].field, Some(PracticeTarget::Library));
    assert_eq!(scenes[3].target, Some(PracticeTarget::Notes));
    assert!(scenes[3].field.is_none());
    assert!(scenes[4].target.is_none());
    assert_eq!(scenes[5].effects, 1);
    assert!(scenes[6].paused);
    assert!(scenes[7].target.is_none());
}
