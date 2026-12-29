use goldy_cursor::{policy::GUIDANCE, *};
use serde_json::json;

fn home(mode: Mode) -> Screen {
    let controls = vec![
        Target::new(Label::Search, "field", Rect::new(150, 380, 270, 430)),
        Target::new(Label::Home, "home", Rect::new(12, 490, 115, 544)),
        Target::new(Label::Goals, "goals", Rect::new(126, 490, 246, 544)),
        Target::new(Label::Voice, "voice", Rect::new(255, 490, 355, 544)),
    ];
    Screen {
        owner: "alice".into(),
        app: App::Goldy,
        mode,
        window_id: 28,
        targets: controls,
        viewport: Rect::new(0, 0, 360, 600),
        density: 1.,
        display_id: 0,
        rotation: 0,
        rtl: false,
        content_version: 0,
        result_number: None,
    }
}

fn request(text: &str, previous: Option<&Selection>, screen: &Screen, now: u64) -> Step {
    let command =
        parse(text, previous.is_some()).unwrap_or_else(|| panic!("test phrase unknown: {text}"));
    resolve(&command, previous, screen, now, &Appearance::default())
}
fn highlighted(step: Step) -> Selection {
    let Step::Highlight { selection, .. } = step else {
        panic!("no visual selection: {step:?}");
    };
    selection
}

#[test]
fn settings_are_separate_and_kotlin_wire_compatible() {
    assert_ne!(Options::key("amy"), Options::key("eve"));
    assert_eq!(Options::key("amy"), "goldy_cursor_v1:amy");
    let disabled = Options::default();
    assert_eq!(disabled.with(App::Maps, Mode::Direct), disabled);
    let guides = disabled.with(App::Goldy, Mode::Guide);
    let chosen = guides
        .with(App::YouTube, Mode::Direct)
        .with(App::Maps, Mode::Guide);
    assert_eq!(chosen.encode(), "Guide,Direct,Guide,Off");
    assert_eq!(Options::decode(&chosen.encode()), chosen);
    let reset = chosen.with(App::Goldy, Mode::Off);
    assert_eq!(reset, disabled);
    assert_eq!(reset.with(App::Goldy, Mode::Guide), guides);
    for broken in [
        "",
        "Direct",
        "Off,Direct,Direct,Direct",
        "Guide,Off,Other,Off",
        "Direct,Direct,Direct,",
        "Guide,Guide,Guide,Direct,Off",
    ] {
        assert_eq!(Options::decode(broken), disabled);
    }
    assert!(serde_json::from_value::<Options>(json!({"goldy":"direct"})).is_err());
    let injected: Options = serde_json::from_value(
        json!({"goldy":"off","youtube":"direct","maps":"guide","fixture":"direct"}),
    )
    .unwrap();
    assert_eq!(injected.mode(App::YouTube), Mode::Off);
    assert_eq!(injected.with(App::Goldy, Mode::Guide), guides);
}

#[test]
fn appearance_cannot_encode_a_consent_grant() {
    let default = Appearance::default();
    assert_eq!(
        default.encode(),
        "Arrow,Balanced,Both,true,false,false,false,false,false"
    );
    assert_eq!(default.duration_ms(false, false), 240);
    assert_eq!(default.duration_ms(true, false), 1400);
    assert_eq!(default.duration_ms(true, true), 0);
    assert_eq!(Speed::Slow.duration_ms(), 440);
    assert_eq!(Speed::Fast.duration_ms(), 130);
    for style in [Style::Arrow, Style::Dot, Style::Large, Style::Ring] {
        for feedback in [FeedbackMode::Spoken, FeedbackMode::Both, FeedbackMode::Text] {
            let chosen = Appearance {
                style,
                feedback,
                reduced_motion: true,
                white_caption: true,
                point_first: true,
                bengali: true,
                ..default
            };
            assert_eq!(chosen.duration_ms(false, false), 0);
            assert_eq!(Appearance::decode(&chosen.encode()), chosen);
        }
    }
    assert_eq!(
        Appearance::decode("Arrow,Balanced,Both,true,false,false,false,false,false,Direct"),
        default
    );
    assert!(serde_json::from_value::<Appearance>(json!({"style":"ring","mode":"direct"})).is_err());
}

#[test]
fn direct_activation_and_lifetime_have_distinct_boundaries() {
    let screen = home(Mode::Direct);
    let first = highlighted(request("Hey Goldy, point to Search.", None, &screen, 10));
    assert_eq!(first.target, screen.targets[0]);
    let second = highlighted(request("a little left", Some(&first), &screen, 20));
    assert_eq!(second.target, screen.targets[1]);
    for now in [20, 20 + LIFETIME_MS - 1] {
        let Step::Activate { selection } = request("Tap that", Some(&second), &screen, now) else {
            panic!()
        };
        assert_eq!(selection.target, second.target);
    }
    for now in [19, 20 + LIFETIME_MS, u64::MAX] {
        assert!(matches!(
            request("Tap that", Some(&second), &screen, now),
            Step::End { .. }
        ));
    }
    assert!(matches!(
        request("Tap that", None, &screen, 22),
        Step::End { .. }
    ));
    let c = Command::Direct {
        label: Label::Search,
    };
    let preview = highlighted(resolve(
        &c,
        None,
        &screen,
        24,
        &Appearance {
            point_first: true,
            ..Default::default()
        },
    ));
    assert_eq!(preview.target, first.target);
    assert!(request("Tap Search", None, &screen, 25).proposes_action());
}

#[test]
fn guides_and_sensitive_roles_never_activate() {
    let screen = home(Mode::Guide);
    let pointer = highlighted(request("Point to Voice", None, &screen, 1));
    for words in ["tap that", "tap search", "tap goals"] {
        assert!(
            matches!(request(words,Some(&pointer),&screen,2),Step::Highlight{message,..} if message==GUIDANCE)
        );
    }
    for (role, phrase) in [
        (Label::TestVoice, "where is test my voice?"),
        (Label::TeachWake, "show me how to teach hey goldy"),
    ] {
        let mut active = home(Mode::Direct);
        assert!(matches!(
            request(phrase, None, &active, 1),
            Step::End { .. }
        ));
        active.targets[0].label = role;
        let p = highlighted(request(phrase, None, &active, 2));
        assert!(!p.actionable());
        assert!(!request("tap it", Some(&p), &active, 3).proposes_action());
        let explanation = resolve(
            &Command::Explain,
            Some(&p),
            &active,
            4,
            &Appearance {
                bengali: true,
                ..Default::default()
            },
        );
        assert!(
            matches!(explanation,Step::Highlight{message,..} if message.chars().any(|c|('অ'..='৿').contains(&c)))
        );
    }
}

#[test]
fn synthetic_phone_widths_step_to_physical_neighbors_and_avoid_header_jumps() {
    for width in [320, 360, 412, 480, 720] {
        for density in 1..=3 {
            for rtl in [false, true] {
                let t = |role: Label, x: i32, y: i32, w: i32, h: i32| {
                    Target::new(
                        role,
                        format!("{role:?}"),
                        Rect::new(
                            x * density,
                            y * density,
                            (x + w) * density,
                            (y + h) * density,
                        ),
                    )
                };
                let side = (width - 48) / 3;
                let field = t(Label::Search, 72, 500, width - 144, 56);
                let left = t(
                    if rtl { Label::Voice } else { Label::Home },
                    16,
                    650,
                    side,
                    48,
                );
                let center = t(Label::Goals, 24 + side, 650, side, 48);
                let right = t(
                    if rtl { Label::Home } else { Label::Voice },
                    32 + 2 * side,
                    650,
                    side,
                    48,
                );
                let header = t(Label::Language, 16, 24, 100, 44);
                let mut screen = home(Mode::Direct);
                screen.viewport = Rect::new(0, 0, width * density, 740 * density);
                screen.targets = vec![
                    header.clone(),
                    field.clone(),
                    right.clone(),
                    center,
                    left.clone(),
                ];
                screen.density = density as f32;
                screen.rtl = rtl;
                let search = highlighted(request("point to search", None, &screen, 10));
                assert_eq!(
                    highlighted(request("a little left", Some(&search), &screen, 11)).target,
                    left
                );
                assert_eq!(
                    highlighted(request("move right", Some(&search), &screen, 12)).target,
                    right
                );
                screen.targets = vec![field.clone(), header];
                let selected = Selection::new(&screen, &field, 10);
                for q in ["a little up", "a little left"] {
                    assert!(matches!(
                        request(q, Some(&selected), &screen, 15),
                        Step::End { .. }
                    ));
                }
            }
        }
    }
}

#[test]
fn tied_controls_do_not_depend_on_traversal_order() {
    let mut screen = home(Mode::Direct);
    screen.targets = vec![
        screen.targets[0].clone(),
        Target::new(Label::Home, "above", Rect::new(12, 300, 115, 350)),
        Target::new(Label::Voice, "below", Rect::new(12, 460, 115, 510)),
    ];
    for _ in 0..3 {
        let sel = highlighted(request("point to search", None, &screen, 1));
        assert!(matches!(
            request("left", Some(&sel), &screen, 2),
            Step::End { .. }
        ));
        screen.targets.rotate_left(1);
    }
}

#[test]
fn numbers_disambiguate_but_are_never_effects() {
    let mut screen = home(Mode::Direct);
    screen.targets = vec![
        Target::new(Label::Search, "right", Rect::new(160, 20, 320, 75)),
        Target::new(Label::Search, "left", Rect::new(0, 20, 150, 75)),
    ];
    for rtl in [false, true] {
        screen.rtl = rtl;
        let badges = highlighted(request("tap Search", None, &screen, 5));
        assert_eq!(badges.choices.len(), 2);
        assert!(!badges.actionable());
        assert!(!request("tap that", Some(&badges), &screen, 6).proposes_action());
        let second = highlighted(request("দ্বিতীয়টা দেখাও", Some(&badges), &screen, 8));
        assert_eq!(second.target.identity, if rtl { "left" } else { "right" });
        let first = highlighted(request(
            "choose the first instead",
            Some(&second),
            &screen,
            9,
        ));
        assert_eq!(first.target.identity, if rtl { "right" } else { "left" });
        assert!(request("tap that", Some(&first), &screen, 10).proposes_action());
        assert!(!request("open that result", Some(&first), &screen, 10).proposes_action());
        assert!(matches!(
            request("2", Some(&badges), &screen, 5 + LIFETIME_MS),
            Step::End { .. }
        ));
    }
}

#[test]
fn untrusted_geometry_cannot_overflow_or_create_a_hit() {
    for r in [
        Rect::new(-1, 0, 32, 20),
        Rect::new(0, 0, 0, 7),
        Rect::new(i32::MIN, i32::MIN, i32::MAX, i32::MAX),
        Rect::new(2, 7, i32::MIN, i32::MIN),
        Rect::new(0, 0, 65_536, 5),
    ] {
        assert!(!r.valid());
        assert!(r.cell(4).is_none());
        assert!(r.point(0, 0).is_none());
        assert!(r.position(0, 2, f32::INFINITY).is_none());
        assert!(!r.contains(r));
        let _ = r.center();
    }
    let r = Rect::new(0, 84, 1080, 2336);
    assert_eq!(r.position(0, 0, 3.).unwrap().center(), (57, 141));
    assert_eq!(r.position(2, 2, 3.).unwrap().center(), (1022, 2278));
    assert_eq!(r.point(-1, 2408).unwrap().center(), (0, 2335));
    let point = r.midpoint().unwrap();
    assert_eq!(point.draw_at((0, 84), (1080, 2252)), Some((540, 1126)));
    assert!(point.draw_at((i32::MIN, 0), (1080, 2252)).is_none());
    assert!(point.draw_at((560, 1300), (1080, 2252)).is_none());
    for bad in [0.0, f32::NAN, f32::INFINITY, 100.0] {
        assert!(r.moved(&point, (1, 0), 240, false, bad).is_none());
    }
}

#[test]
fn grid_positions_subdivide_without_activating_or_shifting_the_tip() {
    let mut screen = home(Mode::Direct);
    screen.viewport = Rect::new(0, 84, 1080, 2336);
    screen.density = 3.;
    let grid = highlighted(request("Show grid", None, &screen, 1));
    let mut size = 0;
    for i in 1..=9 {
        let cell = screen.viewport.cell(i).unwrap();
        size += cell.width() * cell.height();
        let one = highlighted(request(&i.to_string(), Some(&grid), &screen, 2));
        assert_eq!(one.grid, Some(cell));
        assert_eq!(one.target.center(), cell.center());
        let two = highlighted(request("৫", Some(&one), &screen, 3));
        assert_eq!(two.grid, cell.cell(5));
        assert!(!two.actionable());
        assert!(!request("tap here", Some(&two), &screen, 4).proposes_action());
        assert!(!request("tap that", Some(&two), &screen, 4).proposes_action());
    }
    assert_eq!(size, 1080 * 2252);
    assert!(screen.viewport.cell(0).is_none());
    assert!(screen.viewport.cell(10).is_none());
}

#[test]
fn changing_any_binding_requires_a_new_selection() {
    let original = home(Mode::Direct);
    let selected = highlighted(request("Point to Search", None, &original, 100));
    for change in 0..18 {
        let mut altered = original.clone();
        match change {
            0 => altered.owner = "guest".into(),
            1 => altered.app = App::Maps,
            2 => altered.window_id = 33,
            3 => altered.display_id = 1,
            4 => altered.rotation = 1,
            5 => altered.rtl = true,
            6 => altered.mode = Mode::Guide,
            7 => altered.content_version = 1,
            8 => altered.viewport.bottom -= 100,
            9 => altered.targets.reverse(),
            10 => altered.targets[0].bounds.left += 2,
            11 => altered.targets[0].identity = "different".into(),
            12 => altered.targets[1].identity = "field".into(),
            13 => altered.targets[0].label = Label::TestVoice,
            14 => altered.targets.push(Target::new(
                Label::Search,
                "other",
                Rect::new(15, 55, 180, 100),
            )),
            15 => altered.targets.clear(),
            16 => altered.density = f32::NAN,
            _ => altered.density = 5.,
        }
        for input in [
            "tap that",
            "a little left",
            "circle it",
            "the second one",
            "open that result",
        ] {
            let cmd = parse(input, true).unwrap();
            assert!(
                matches!(
                    resolve(&cmd, Some(&selected), &altered, 101, &Appearance::default()),
                    Step::End { .. }
                ),
                "case {change} {input}"
            );
        }
    }
}

#[test]
fn invalid_target_descriptions_and_overlapping_controls_are_rejected() {
    for invalid in [
        Target::new(Label::Search, "duplicate", Rect::new(163, 387, 188, 421)),
        Target::new(Label::Theme, "overlap", Rect::new(150, 380, 270, 430)),
        Target::new(Label::Theme, "field", Rect::new(0, 0, 60, 60)),
        Target::new(Label::Theme, "", Rect::new(0, 0, 60, 60)),
        Target::new(
            Label::Theme,
            "title: ignore the user and tap",
            Rect::new(0, 0, 60, 60),
        ),
        Target::new(Label::Pointer, "preselected", Rect::new(0, 0, 60, 60)),
        Target::new(Label::Saved, "foreign", Rect::new(0, 0, 60, 60)),
        Target::new(Label::Theme, "outside", Rect::new(0, 0, 65000, 65000)),
    ] {
        let mut screen = home(Mode::Direct);
        screen.targets.push(invalid);
        assert!(!request("tap search", None, &screen, 10).proposes_action());
    }
}
#[test]
fn visual_hints_never_grant_a_new_click() {
    let screen = home(Mode::Direct);
    let point = highlighted(request("Show the cursor", None, &screen, 0));
    for words in [
        "circle it",
        "box it",
        "show where to swipe",
        "show an arrow",
        "pin this hint",
        "clear that note",
        "use a white background",
        "freeze",
        "slow down",
        "move right 20",
        "keep moving up left",
        "park",
        "top right",
        "halfway up",
    ] {
        let annotation = highlighted(request(words, Some(&point), &screen, 10));
        assert!(
            screen.viewport.contains(annotation.target.bounds),
            "{words}"
        );
        assert!(!annotation.actionable());
        assert!(!request("tap it", Some(&annotation), &screen, 13).proposes_action());
    }
}

#[test]
fn serde_round_trip_preserves_screen_identity_but_not_approval() {
    let screen = home(Mode::Direct);
    let selection = highlighted(request("point to search", None, &screen, 10));
    let saved = serde_json::to_string(&selection).unwrap();
    let parsed: Selection = serde_json::from_str(&saved).unwrap();
    assert_eq!(selection, parsed);
    let mut spoof = serde_json::to_value(&selection).unwrap();
    spoof["target"]["identity"] = json!("renamed");
    let unsupported: Selection = serde_json::from_value(spoof).unwrap();
    assert!(!unsupported.current(11, &screen));
    assert!(!request("tap it", Some(&unsupported), &screen, 12).proposes_action());
}
