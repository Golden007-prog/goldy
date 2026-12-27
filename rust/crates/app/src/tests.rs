use super::*;

#[test]
fn renders_each_surface_at_narrow_and_wide_sizes() {
    for size in [vec2(320., 640.), vec2(360., 802.67), vec2(480., 880.)] {
        let ctx = egui::Context::default();
        let mut client = Client::new(None);
        for dark in [false, true] {
            client.session.account.assistant.settings.dark_mode = dark;
            for page in HOME..=PHRASES {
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
