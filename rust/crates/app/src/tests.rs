use super::*;

#[test]
fn renders_each_surface_at_narrow_and_wide_sizes() {
    for size in [vec2(320., 640.), vec2(360., 802.67), vec2(480., 880.)] {
        let ctx = egui::Context::default();
        let mut client = Client::new(None);
        for dark in [false, true] {
            client.session.account.assistant.settings.dark_mode = dark;
            for page in HOME..=TASKS {
                client.change_page(page);
                let output = ctx.run(
                    egui::RawInput {
                        screen_rect: Some(egui::Rect::from_min_size(pos2(0., 0.), size)),
                        focused: true,
                        ..Default::default()
                    },
                    |ctx| client.render(ctx),
                );
                assert!(
                    !ctx.tessellate(output.shapes, output.pixels_per_point)
                        .is_empty()
                );
                assert_eq!(client.targets.len(), 4);
                for control in &client.targets {
                    assert!(control.valid());
                    assert!(
                        control.bounds.width() >= 48 && control.bounds.height() >= 48,
                        "{:?}",
                        control.bounds
                    );
                }
            }
        }
    }
}

#[test]
fn guide_never_taps_and_stop_invalidates() {
    let ctx = egui::Context::default();
    let mut client = Client::new(None);
    client.mode = Mode::Guide;
    let _ = ctx.run(
        egui::RawInput {
            screen_rect: Some(egui::Rect::from_min_size(pos2(0., 0.), vec2(380., 800.))),
            focused: true,
            ..Default::default()
        },
        |ctx| {
            client.render(ctx);
            client.submit("Point to Goals", ctx);
            assert!(
                client.selection.is_some(),
                "{:?} {}",
                client.targets,
                client.message
            );
            client.submit("Tap it", ctx);
            assert_eq!(client.page, HOME);
            client.submit("Goldy stop", ctx);
            assert!(client.selection.is_none());
        },
    );
}

#[test]
fn closing_the_system_editor_only_updates_the_active_draft() {
    let mut app = Client::new(None);
    app.change_page(PRACTICE);
    let lesson = app.lesson.feedback.clone();
    let original = app.session.snapshot().unwrap();
    app.accept_edit(Field::Query, Some("Tap that".into()));
    assert_eq!(app.query, "Tap that");
    assert_eq!(app.lesson.feedback, lesson);
    assert_eq!(app.session.snapshot().unwrap(), original);
    app.accept_edit(Field::Query, Some("Goldy stop\nTap it".into()));
    assert_eq!(app.query, "Tap that");
    app.accept_edit(Field::Draft, Some("नमस्ते\nবাংলা 🎤".into()));
    app.accept_edit(Field::Draft, Some("x".repeat(1025)));
    app.accept_edit(Field::Draft, None);
    app.accept_edit(Field::Filter, Some("সঙ্গীত".into()));
    assert_eq!(app.draft, "नमस्ते\nবাংলা 🎤");
    assert_eq!(app.filter, "সঙ্গীত");
    assert_eq!(app.session.snapshot().unwrap(), original);
    app.stop();
    assert!(app.query.is_empty());
}

#[test]
fn guest_and_two_google_users_cannot_read_one_anothers_snapshots() {
    let dir = std::env::temp_dir().join(format!(
        "goldy-rust-account-{}-{}",
        std::process::id(),
        unix_ms()
    ));
    let a = "20a9c822-3921-4455-b745-fbf05c66b3a4";
    let b = "438623b1-72ad-46de-b897-e96ca8da1a47";
    let mut alice = Client::for_owner(Some(dir.clone()), a);
    alice.session.account.cursor.enabled = true;
    alice.session.account.assistant.settings.dark_mode = true;
    alice.save().unwrap();
    assert!(storage::load_for(&dir, b).is_none());
    assert!(storage::load_for(&dir, OWNER).is_none());
    let reopened = Client::for_owner(Some(dir.clone()), a);
    assert_eq!(reopened.session.owner(), a);
    assert!(reopened.session.account.cursor.enabled);
    assert_eq!(reopened.mode, Mode::Guide);
    assert!(reopened.selection.is_none());
    std::fs::remove_file(dir.join("goldy.json")).unwrap();
    std::fs::remove_dir(dir).unwrap();
}
