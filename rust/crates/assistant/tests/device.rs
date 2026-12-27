use chrono::{DateTime, NaiveDate};
use goldy_assistant::{
    alerts::*,
    shortcuts::{self, Input, Travel},
    *,
};

fn at(text: &str) -> i64 {
    DateTime::parse_from_rfc3339(text)
        .unwrap()
        .timestamp_millis()
}
fn session() -> Session {
    Session::typed("owner", at("2026-12-28T09:00:00Z"), 330)
}

#[test]
fn workout_timer_keeps_elapsed_seconds_and_fails_safe_after_a_clock_edit() {
    let mut state = State::new("owner");
    let start = Session::typed("owner", at("2026-12-28T23:59:45Z"), 0);
    let next = Session::typed("owner", at("2026-12-29T00:00:15Z"), 0);
    assert_eq!(
        handle(&mut state, &start, "start focus for 2 minutes").kind,
        Kind::Updated
    );
    let mut restored = State::restore("owner", &serde_json::to_string(&state).unwrap()).unwrap();
    assert!(restored.refresh(&next));
    assert_eq!(restored.life.focus_seconds, 15);
    assert_eq!(restored.life.focus_remaining, 90);
    assert!(restored.refresh(&next));
    assert_eq!(restored.life.focus_remaining, 90);
    assert!(restored.refresh(&start));
    assert!(restored.life.focus_started_ms.is_none());
    assert_eq!(restored.life.focus_remaining, 90);
    assert!(!restored.refresh(&Session::typed("other", 0, 0)));
}

#[test]
fn shortcut_previews_exclude_private_data_and_trust_only_builtin_origins() {
    assert_eq!(shortcuts::directory().len(), 36);
    assert!(
        shortcuts::search("", false, None)
            .iter()
            .all(|s| s.public_link())
    );
    assert_eq!(
        shortcuts::search("weather", true, Some("Travel"))[0].id,
        "Forecast"
    );
    let session = session();
    let travel = shortcuts::prepare(
        "Directions",
        Input {
            text: "Tea & Co",
            secondary: "ভিডিও",
            travel: Travel::Walking,
            ..Default::default()
        },
        &session,
    )
    .unwrap();
    let url = travel.url.unwrap();
    assert!(url.starts_with("https://www.google.com/maps/dir/?api=1&destination=Tea%20%26%20Co&travelmode=walking&origin=%"));
    assert!(!url.contains("dir_action"));
    for text in [
        "https://example.invalid",
        "upi pin",
        "my email is test@example.invalid",
        "javascript:run",
        "Where is ৯ ৮ ৭ ৬",
        "my address contact number",
        "home address",
        "hey goldy, search for me",
        "first\nsecond",
    ] {
        assert!(
            shortcuts::prepare(
                "YouTube",
                Input {
                    text,
                    ..Default::default()
                },
                &session
            )
            .is_none(),
            "{text}"
        );
    }
    for entry in shortcuts::directory() {
        let input = Input {
            text: entry.hint,
            day: Some("2026-12-29".parse().unwrap()),
            start: Some("11:10"),
            ..Default::default()
        };
        let preview = shortcuts::prepare(entry.id, input, &session);
        assert!(preview.is_some(), "{}", entry.id);
        assert_eq!(preview.unwrap().url.is_some(), entry.public_link());
    }
    assert!(shortcuts::prepare("Unknown", Input::default(), &session).is_none());
}

#[test]
fn shortcut_dates_are_future_bound_and_reject_skipped_or_ambiguous_hours() {
    for (start, day) in [
        ("2026-03-28T10:00:00Z", "2026-03-29"),
        ("2026-10-24T10:00:00Z", "2026-10-25"),
    ] {
        let london = Session::typed("owner", at(start), 0)
            .with_zone("Europe/London")
            .unwrap();
        assert!(
            shortcuts::prepare(
                "Event",
                Input {
                    text: "Study",
                    day: Some(day.parse().unwrap()),
                    start: Some("01:30"),
                    ..Default::default()
                },
                &london
            )
            .is_none()
        );
    }
    let input = |day: &str, time: &'static str| Input {
        text: "Class",
        day: Some(day.parse::<NaiveDate>().unwrap()),
        start: Some(time),
        ..Default::default()
    };
    for (day, time) in [
        ("2027-01-04", "10:00"),
        ("2026-12-28", "14:00"),
        ("2026-12-29", "24:01"),
    ] {
        assert!(shortcuts::prepare("Event", input(day, time), &session()).is_none());
    }
    let preview = shortcuts::prepare("Event", input("2026-12-28", "15:00"), &session()).unwrap();
    assert_eq!(preview.start_ms, Some(at("2026-12-28T09:30:00Z")));
    assert_eq!(preview.end_ms, Some(at("2026-12-28T10:00:00Z")));
}

fn rule() -> Rule {
    Rule {
        package: "com.whatsapp".into(),
        reason: Reason::Important,
        priority: Priority::Any,
        age_minutes: 5,
        sender: Sender::Any,
        buttons: None,
    }
}
fn note<'a>(key: &'a str, body: &'a str) -> Notice<'a> {
    Notice {
        key,
        package: "com.whatsapp",
        posted_ms: 1000,
        importance: 4,
        sender: Sender::Direct,
        has_buttons: false,
        public: true,
        same_user: true,
        body,
        extra: "",
    }
}
fn access() -> Access {
    Access {
        granted: true,
        unlocked: true,
        personal_profile: true,
    }
}

#[test]
fn alert_access_is_local_explicit_and_revocable() {
    let ctx = Session::typed("owner", 1100, 0);
    let mut state = State::new("owner");
    let items = [note("k", "Urgent meeting with a private person")];
    assert!(state.public_alerts(&ctx, &access(), &items).is_none());
    assert!(!state.set_alert_rules(&Session::verified_voice("owner", 1100, 0), vec![rule()]));
    assert!(!state.set_alert_rules(
        &ctx,
        vec![Rule {
            package: "net.one97.paytm".into(),
            ..rule()
        }]
    ));
    assert!(!state.set_alert_rules(
        &ctx,
        vec![Rule {
            reason: Reason::Weather,
            ..rule()
        }]
    ));
    assert!(state.set_alert_rules(&ctx, vec![rule(), rule()]));
    assert_eq!(state.settings.alert_rules.len(), 1);
    assert!(
        state
            .public_alerts(&Session::typed("other", 1100, 0), &access(), &items)
            .is_none()
    );
    assert!(
        state
            .public_alerts(
                &ctx,
                &Access {
                    unlocked: false,
                    ..access()
                },
                &items
            )
            .is_none()
    );
    assert!(
        state
            .public_alerts(
                &ctx,
                &Access {
                    personal_profile: false,
                    ..access()
                },
                &items
            )
            .is_none()
    );
    assert!(
        state
            .public_alerts(
                &ctx,
                &Access {
                    granted: false,
                    ..access()
                },
                &items
            )
            .is_none()
    );
    let summary = state.public_alerts(&ctx, &access(), &items).unwrap();
    assert_eq!(summary.high_priority, 1);
    assert_eq!(summary.items[0].app, "WhatsApp");
    assert_eq!(summary.items[0].reason, Reason::Urgent);
    assert_eq!(summary.next_expiry_ms, Some(301000));
    assert!(
        !serde_json::to_string(&summary)
            .unwrap()
            .contains("private person")
    );
    assert_eq!(
        state
            .public_alerts(&Session::typed("owner", 301000, 0), &access(), &items)
            .unwrap()
            .total,
        0
    );
    assert!(state.set_alert_rules(&ctx, vec![]));
    assert!(state.public_alerts(&ctx, &access(), &items).is_none());
}

#[test]
fn alert_filters_prevent_private_or_duplicate_data_from_escaping() {
    let ctx = Session::typed("owner", 1100, 0);
    let mut state = State::new("owner");
    let settings = Rule {
        reason: Reason::Meeting,
        sender: Sender::Direct,
        buttons: Some(false),
        priority: Priority::High,
        ..rule()
    };
    assert!(state.set_alert_rules(&ctx, vec![settings]));
    let items = [
        note("k", "Urgent meeting with Pat"),
        note("k", "Urgent meeting with Pat"),
        note("a", "Urgent meeting OTP ৯৮৭৬"),
        note("b", "Meeting ₹200"),
        note("c", "Meeting ১২ ৩ ৪"),
        note("d", "Meeting login link"),
        note("e", "Meeting coupon"),
        note("f", "Meeting https://example.invalid"),
        note("g", "Meeting payment"),
        note("h", "Meeting १ २ ３ ৪"),
        note("i", "Urgent"),
        Notice {
            same_user: false,
            ..note("j", "Meeting")
        },
        Notice {
            public: false,
            ..note("l", "Meeting")
        },
        Notice {
            sender: Sender::Group,
            ..note("m", "Meeting")
        },
        Notice {
            has_buttons: true,
            ..note("n", "Meeting")
        },
        Notice {
            importance: 3,
            ..note("o", "Meeting")
        },
        Notice {
            posted_ms: 1200,
            ..note("p", "Meeting")
        },
        Notice {
            extra: "passcode",
            ..note("q", "Meeting")
        },
        Notice {
            package: "com.google.android.gm",
            ..note("r", "Meeting")
        },
    ];
    let summary = state.public_alerts(&ctx, &access(), &items).unwrap();
    assert_eq!(summary.total, 1, "{summary:?}");
    assert_eq!(summary.items[0].reason, Reason::Meeting);
    let serialized = serde_json::to_string(&state).unwrap();
    assert!(!serialized.contains("Pat"));
    assert!(!serialized.contains("১২"));
    assert!(State::restore("owner", &serialized).is_some());
}

#[test]
fn streaks_are_private_checkins_with_one_undo_per_day() {
    let mut state = State::new("owner");
    let ctx = session();
    let tomorrow = Session::typed("owner", at("2026-12-29T09:00:00Z"), 330);
    assert_eq!(
        handle(&mut state, &ctx, "add streak Aru").kind,
        Kind::Updated
    );
    assert_eq!(
        handle(&mut state, &ctx, "add streak ARU").kind,
        Kind::Clarify
    );
    assert_eq!(
        handle(&mut state, &ctx, "mark streak Aru").kind,
        Kind::Updated
    );
    assert_eq!(
        handle(&mut state, &ctx, "mark streak Aru").kind,
        Kind::Clarify
    );
    assert_eq!(
        handle(&mut state, &tomorrow, "mark streak Aru").kind,
        Kind::Updated
    );
    let card = handle(&mut state, &tomorrow, "preview streak card Aru");
    assert!(
        matches!(&card.actions[..],[Action::Preview{text,..}] if text.contains("2 days") && !text.contains("Aru"))
    );
    assert_eq!(
        handle(&mut state, &tomorrow, "undo streak Aru").kind,
        Kind::Updated
    );
    assert_eq!(
        handle(&mut state, &tomorrow, "undo streak Aru").kind,
        Kind::Clarify
    );
    assert_eq!(
        state.life.check_ins.entries()[0].count("2026-12-29".parse().unwrap()),
        1
    );
    assert_eq!(
        state.life.check_ins.entries()[0].count("2026-12-30".parse().unwrap()),
        0
    );
}
