use super::*;

#[test]
fn groups_pages_search_and_last_id_use_the_local_catalog() {
    let mut app = Client::new(None);
    app.change_page(TASKS);
    app.submit_task("");
    let first = app.tasks.results.as_ref().unwrap();
    assert_eq!(first.total, TOTAL);
    assert_eq!(first.items.len(), PAGE);
    let previous_id = first.items.last().unwrap().id;
    app.tasks.list(PAGE);
    assert_eq!(
        app.tasks.results.as_ref().unwrap().items[0].id,
        previous_id + 1
    );
    app.tasks.group = Some(0);
    app.submit_task("fractions");
    let matches = app.tasks.results.as_ref().unwrap();
    assert!(!matches.items.is_empty());
    assert!(
        matches
            .items
            .iter()
            .all(|c| c.group == 0 && c.title.contains("Fractions"))
    );
    app.submit_task("unknownzzzz");
    assert_eq!(app.tasks.results.as_ref().unwrap().total, 0);
    app.submit_task(&TOTAL.to_string());
    let last = app.tasks.results.as_ref().unwrap();
    assert_eq!(last.total, 1);
    assert_eq!(last.items[0].id, TOTAL);
    assert_eq!(app.tasks.group, None);
    app.submit_task("#0");
    assert_eq!(app.tasks.results.as_ref().unwrap().total, 0);
    app.submit_task(&"z".repeat(81));
    assert!(!app.message.is_empty());
    app.submit_task("Goldy stop");
    assert_eq!(app.page, HOME);
}

#[test]
fn local_lesson_never_records_or_mutates_an_account() {
    let mut app = Client::new(None);
    #[cfg(not(target_os = "android"))]
    {
        app.studio = Some(studio::Studio::new(mic::Mic::default()));
    }
    app.change_page(TASKS);
    let original = app.session.snapshot().unwrap();
    app.tasks.begin(1);
    let ctx = egui::Context::default();
    for words in [
        "Hey Goldy, point to Search",
        "A little left",
        "Tap that",
        "Create draft",
    ] {
        app.submit(words, &ctx);
    }
    let scene = app.tasks.frame.as_ref().unwrap();
    assert_eq!(scene.effects, 2);
    assert!(scene.output.contains(&scene.card.left));
    assert!(scene.output.contains(&scene.card.right));
    app.submit("Undo", &ctx);
    assert!(app.tasks.frame.as_ref().unwrap().output.is_empty());
    app.submit("I’ll take over", &ctx);
    assert!(app.tasks.frame.as_ref().unwrap().paused);
    app.submit("Tap that", &ctx);
    assert_eq!(app.tasks.frame.as_ref().unwrap().effects, 3);
    app.submit("Resume", &ctx);
    app.submit("Start over", &ctx);
    assert!(app.tasks.commands.is_empty());
    assert_eq!(app.session.snapshot().unwrap(), original);
    app.submit("Goldy stop", &ctx);
    assert!(!app.tasks.playing());
    assert!(app.tasks.commands.is_empty());
    assert_eq!(app.page, HOME);
    assert_eq!(app.mode, Mode::Off);
    #[cfg(not(target_os = "android"))]
    assert_eq!(app.studio.unwrap().microphone_attempts(), 0);
}

#[test]
fn stale_and_unrecognized_input_cannot_reuse_a_point_or_retain_the_transcript() {
    let mut app = Client::new(None);
    app.change_page(TASKS);
    app.tasks.begin(TOTAL);
    app.submit_task("The second one");
    assert_eq!(app.tasks.frame.as_ref().unwrap().target, Some(1));
    app.tasks.deadline = Some(0);
    app.submit_task("Tap that");
    assert_eq!(app.tasks.frame.as_ref().unwrap().effects, 0);
    app.submit_task("The first one");
    app.submit_task("Tap Pay");
    app.submit_task("Unknown sample request");
    assert!(!app.tasks.commands.join(" ").contains("Pay"));
    assert!(!app.tasks.commands.join(" ").contains("sample"));
    app.submit_task("Tap that");
    assert_eq!(app.tasks.frame.as_ref().unwrap().effects, 0);
    app.change_page(VOICE);
    assert!(app.tasks.commands.is_empty());
    assert!(!app.tasks.playing());
}

/// Drive the egui widgets through hit testing using the actual laid-out
/// text, including the lesson control on a narrow phone.
#[test]
fn touch_navigation_only_affects_the_exercise() {
    use egui::{Event, Modifiers, PointerButton, Pos2, Rect, Shape};
    for size in [vec2(320., 675.), vec2(390., 844.)] {
        let ctx = egui::Context::default();
        let mut app = Client::new(None);
        app.change_page(VOICE);
        let render = |app: &mut Client, events: Vec<Event>| {
            ctx.run(
                egui::RawInput {
                    screen_rect: Some(Rect::from_min_size(Pos2::ZERO, size)),
                    focused: true,
                    events,
                    ..Default::default()
                },
                |ctx| app.render(ctx),
            )
        };
        let click = |app: &mut Client, label: &str| {
            render(app, vec![]);
            let output = render(app, vec![]);
            let pos = output
                .shapes
                .iter()
                .find_map(|item| {
                    if let Shape::Text(text) = &item.shape
                        && text.galley.text().starts_with(label)
                    {
                        let center = text.visual_bounding_rect().center();
                        if item.clip_rect.contains(center) {
                            return Some(center);
                        }
                    }
                    None
                })
                .unwrap_or_else(|| panic!("Missing visible {label} at {size:?}"));
            for pressed in [true, false] {
                render(
                    app,
                    vec![
                        Event::PointerMoved(pos),
                        Event::PointerButton {
                            pos,
                            pressed,
                            button: PointerButton::Primary,
                            modifiers: Modifiers::NONE,
                        },
                    ],
                );
            }
        };
        click(&mut app, "Start practice");
        click(&mut app, "Explore tasks");
        assert_eq!(app.page, TASKS);
        click(&mut app, "Next");
        assert_eq!(app.tasks.offset, PAGE);
        click(&mut app, "Prev");
        click(&mut app, "#1 ");
        click(&mut app, "Try “Hey Goldy");
        click(&mut app, "Try “A little left");
        assert_eq!(app.tasks.frame.as_ref().unwrap().target, Some(0));
        click(&mut app, "Try “Tap that");
        click(&mut app, "Try “Create draft");
        assert_eq!(app.tasks.frame.as_ref().unwrap().effects, 2);
        click(&mut app, "Undo");
        assert!(app.tasks.frame.as_ref().unwrap().output.is_empty());
        click(&mut app, "I’ll take over");
        assert!(app.tasks.frame.as_ref().unwrap().paused);
        click(&mut app, "Restart");
        assert_eq!(app.tasks.frame.as_ref().unwrap().effects, 0);
        click(&mut app, "All tasks");
        click(&mut app, "Pick for me");
        assert!(app.tasks.playing());
        click(&mut app, "Stop");
        assert_eq!(app.page, HOME);
        assert!(!app.tasks.playing());
    }
}

#[test]
fn losing_focus_requires_a_new_selection_and_command_history_is_bounded() {
    let mut app = Client::new(None);
    app.change_page(TASKS);
    app.tasks.begin(TOTAL);
    app.submit_task("The second one");
    let ctx = egui::Context::default();
    let _ = ctx.run(
        egui::RawInput {
            screen_rect: Some(egui::Rect::from_min_size(pos2(0., 0.), vec2(320., 640.))),
            focused: false,
            ..Default::default()
        },
        |ctx| app.render(ctx),
    );
    assert!(app.tasks.frame.as_ref().unwrap().target.is_none());
    app.submit_task("Tap that");
    assert_eq!(app.tasks.frame.as_ref().unwrap().effects, 0);
    app.submit_task("Start over");
    for _ in 0..MAX_CMDS {
        app.submit_task("The first one");
    }
    assert_eq!(app.tasks.commands.len(), MAX_CMDS);
    app.submit_task("Tap that");
    assert!(!app.tasks.playing());
    assert!(app.tasks.commands.is_empty());
    assert_eq!(app.page, TASKS);
}
