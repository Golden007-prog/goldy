//! CPU rendering of real egui frames for CI. No emulator, display server or shell screenshot.
use super::*;
use egui::{
    ColorImage, ImageData, Pos2, TextureId,
    epaint::{Primitive, Vertex},
};
use std::{collections::HashMap, fs::File, io::BufWriter, path::Path};

fn edge(a: Pos2, b: Pos2, p: Pos2) -> f32 {
    (p.x - a.x) * (b.y - a.y) - (p.y - a.y) * (b.x - a.x)
}
struct Canvas {
    width: usize,
    height: usize,
    pixels: Vec<u8>,
}
impl Canvas {
    fn triangle(&mut self, triangle: [Vertex; 3], clip: egui::Rect, texture: &ColorImage) {
        let [a, b, c] = triangle;
        let area = edge(a.pos, b.pos, c.pos);
        if area.abs() < 0.00001 {
            return;
        }
        let bounds = egui::Rect::from_points(&[a.pos, b.pos, c.pos]).intersect(clip);
        let min_x = bounds.min.x.floor() as usize;
        let max_x = (bounds.max.x.ceil() as usize).min(self.width);
        let min_y = bounds.min.y.floor() as usize;
        let max_y = (bounds.max.y.ceil() as usize).min(self.height);
        for y in min_y..max_y {
            for x in min_x..max_x {
                let point = pos2(x as f32 + 0.5, y as f32 + 0.5);
                let u = edge(b.pos, c.pos, point) / area;
                let v = edge(c.pos, a.pos, point) / area;
                let w = 1. - u - v;
                if u < -0.000001 || v < -0.000001 || w < -0.000001 {
                    continue;
                }
                let uv = a.uv.to_vec2() * u + b.uv.to_vec2() * v + c.uv.to_vec2() * w;
                let tx = ((uv.x * texture.size[0] as f32) as usize).min(texture.size[0] - 1);
                let ty = ((uv.y * texture.size[1] as f32) as usize).min(texture.size[1] - 1);
                let sample = texture[(tx, ty)];
                let channel = |i: usize| {
                    (a.color[i] as f32 * u + b.color[i] as f32 * v + c.color[i] as f32 * w)
                        * sample[i] as f32
                        / 255.
                };
                let offset = (y * self.width + x) * 3;
                for i in 0..3 {
                    let previous = self.pixels[offset + i];
                    self.pixels[offset + i] =
                        (channel(i) + previous as f32 * (1. - channel(3) / 255.)).round() as u8;
                }
            }
        }
    }
    fn save(&self, path: &Path) {
        let mut png = png::Encoder::new(
            BufWriter::new(File::create(path).unwrap()),
            self.width as u32,
            self.height as u32,
        );
        png.set_color(png::ColorType::Rgb);
        png.set_depth(png::BitDepth::Eight);
        png.write_header()
            .unwrap()
            .write_image_data(&self.pixels)
            .unwrap();
    }
}

fn frame(
    page: usize,
    dark: bool,
    width: usize,
    height: usize,
    task_steps: Option<&[&str]>,
) -> Canvas {
    let ctx = egui::Context::default();
    let mut client = Client::new(None);
    #[cfg(not(target_os = "android"))]
    {
        client.studio = Some(studio::Studio::new(crate::mic::Mic::default()));
    }
    client.session.account.assistant.settings.dark_mode = dark;
    client.change_page(page);
    if let Some(commands) = task_steps {
        client.tasks.begin(1);
        for step in commands {
            client.submit_task(step);
        }
    }
    let mut textures: HashMap<TextureId, ColorImage> = HashMap::new();
    let mut canvas = Canvas {
        width,
        height,
        pixels: vec![if dark { 5 } else { 250 }; width * height * 3],
    };
    for index in 0..3 {
        let output = ctx.run(
            egui::RawInput {
                screen_rect: Some(egui::Rect::from_min_size(
                    Pos2::ZERO,
                    vec2(width as f32, height as f32),
                )),
                focused: true,
                time: Some(index as f64 * 0.15),
                ..Default::default()
            },
            |ctx| {
                if page == usize::MAX {
                    ctx.set_visuals(if dark {
                        egui::Visuals::dark()
                    } else {
                        egui::Visuals::light()
                    });
                    login::show(ctx, login::Phase::Welcome, "");
                    return;
                }
                client.render(ctx);
                if index == 0 && page == PRACTICE {
                    client.submit("Point to Search", ctx)
                }
            },
        );
        for (key, change) in output.textures_delta.set {
            let ImageData::Color(image) = change.image;
            if let Some([left, top]) = change.pos {
                let existing = textures.get_mut(&key).unwrap();
                for y in 0..image.size[1] {
                    for x in 0..image.size[0] {
                        existing[(x + left, y + top)] = image[(x, y)]
                    }
                }
            } else {
                textures.insert(key, (*image).clone());
            }
        }
        if index == 2 {
            for item in ctx.tessellate(output.shapes, output.pixels_per_point) {
                let Primitive::Mesh(mesh) = item.primitive else {
                    panic!("unexpected non-mesh draw call")
                };
                for indices in mesh.indices.chunks_exact(3) {
                    let tri =
                        [indices[0], indices[1], indices[2]].map(|n| mesh.vertices[n as usize]);
                    canvas.triangle(tri, item.clip_rect, &textures[&mesh.texture_id]);
                }
            }
        }
    }
    canvas
}
#[test]
fn native_frames_have_contrast_and_controls_in_both_palettes() {
    let out = std::env::var_os("GOLDY_SCREENSHOTS").map(PathBuf::from);
    for dark in [false, true] {
        for (page, name) in [
            (HOME, "home"),
            (PRACTICE, "practice"),
            (VOICE, "voice"),
            (GOALS, "goals"),
        ] {
            let image = frame(page, dark, 390, 844, None);
            let bright = image.pixels.iter().filter(|p| **p >= 210).count();
            let dark_pixels = image.pixels.iter().filter(|p| **p <= 50).count();
            assert!(bright > 1000 && dark_pixels > 1000, "{name} dark={dark}");
            if let Some(dir) = &out {
                std::fs::create_dir_all(dir).unwrap();
                image.save(&dir.join(format!(
                    "{name}-{}.png",
                    if dark { "dark" } else { "light" }
                )));
            }
        }
    }
}

#[test]
fn task_browser_point_and_draft_are_distinct_in_both_palettes() {
    let out = std::env::var_os("GOLDY_SCREENSHOTS").map(PathBuf::from);
    let commands = [
        "Hey Goldy, point to Search",
        "A little left",
        "Tap that",
        "Create draft",
    ];
    for dark in [false, true] {
        let mut previous: Option<Canvas> = None;
        for (name, steps) in [
            ("tasks", None),
            ("task", Some(&commands[..2])),
            ("task-draft", Some(&commands[..])),
        ] {
            let image = frame(TASKS, dark, 390, 844, steps);
            let contrasting = image
                .pixels
                .chunks_exact(3)
                .filter(|p| if dark { p[0] > 200 } else { p[0] < 50 })
                .count();
            assert!(contrasting > 1200, "{name} dark={dark} contrast");
            if let Some(prev) = previous {
                let changes = image
                    .pixels
                    .iter()
                    .zip(&prev.pixels)
                    .filter(|(a, b)| a.abs_diff(**b) > 100)
                    .count();
                assert!(changes > 2000, "{name} dark={dark} differs");
            }
            if let Some(dir) = &out {
                std::fs::create_dir_all(dir).unwrap();
                image.save(&dir.join(format!(
                    "{name}-{}.png",
                    if dark { "dark" } else { "light" }
                )));
            }
            previous = Some(image);
        }
    }
}

#[test]
fn private_google_entry_matches_native_mobile_size() {
    let out = std::env::var_os("GOLDY_SCREENSHOTS").map(PathBuf::from);
    for dark in [false, true] {
        let image = frame(usize::MAX, dark, 390, 844, None);
        let contrast = image
            .pixels
            .chunks_exact(3)
            .filter(|p| if dark { p[0] > 200 } else { p[0] < 50 })
            .count();
        assert!(contrast > 1000);
        if let Some(dir) = &out {
            std::fs::create_dir_all(dir).unwrap();
            image.save(&dir.join(if dark {
                "login-dark.png"
            } else {
                "login-light.png"
            }));
        }
    }
}
