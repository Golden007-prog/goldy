//! Use platform fonts for script coverage without shipping additional fonts or downloading them.
use eframe::egui::{Context, FontData, FontDefinitions, FontFamily};

pub(super) fn load(ctx: &Context) {
    let mut fonts = FontDefinitions::default();
    for script in [
        "Devanagari",
        "Bengali",
        "Tamil",
        "Telugu",
        "Gujarati",
        "Kannada",
        "Malayalam",
        "Gurmukhi",
        "Oriya",
        "Arabic",
    ] {
        let name = format!("NotoSans{script}");
        let files = [
            format!("/system/fonts/{name}-Regular.ttf"),
            format!("/system/fonts/{name}-VF.ttf"),
            format!("/usr/share/fonts/truetype/noto/{name}-Regular.ttf"),
        ];
        if let Some(bytes) = files.iter().find_map(|file| std::fs::read(file).ok()) {
            fonts
                .font_data
                .insert(name.clone(), FontData::from_owned(bytes).into());
            fonts
                .families
                .entry(FontFamily::Proportional)
                .or_default()
                .push(name);
        }
    }
    ctx.set_fonts(fonts);
}
