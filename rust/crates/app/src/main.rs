fn main() -> eframe::Result<()> {
    goldy_app::launch(
        eframe::NativeOptions {
            viewport: eframe::egui::ViewportBuilder::default()
                .with_inner_size([460., 800.])
                .with_min_inner_size([320., 530.]),
            ..Default::default()
        },
        std::env::var_os("GOLDY_DATA_DIR").map(Into::into),
    )
}
