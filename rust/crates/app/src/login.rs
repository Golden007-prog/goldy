//! The login screen cannot access a microphone, exercise history or device controls.
use super::egui::{self, Button, RichText, vec2};
#[derive(Default, PartialEq, Clone, Copy)]
pub(super) enum Phase {
    #[default]
    Checking,
    Welcome,
    Browser,
    Exchange,
    Problem,
    Offline,
    Member,
}
#[derive(Clone, Copy)]
pub(super) enum Action {
    Begin,
    Guest,
    Cancel,
    Forget,
    Retry,
}

pub(super) fn show(ctx: &egui::Context, phase: Phase, message: &str) -> Option<Action> {
    let mut action = None;
    let dark = ctx.style().visuals.dark_mode;
    let ink = egui::Color32::from_gray(if dark { 249 } else { 16 });
    let paper = egui::Color32::from_gray(if dark { 10 } else { 249 });
    let soft = egui::Color32::from_gray(if dark { 180 } else { 88 });
    let panel = egui::Frame::new()
        .fill(paper)
        .inner_margin(egui::Margin::symmetric(22, 0));
    egui::CentralPanel::default().frame(panel).show(ctx, |ui| {
        let gap = (ui.available_height() * 0.09).clamp(26., 92.);
        egui::ScrollArea::vertical().show(ui, |ui| {
            ui.vertical_centered(|ui| {
                action = form(ui, phase, message, gap, ink, paper, soft);
            });
        });
    });
    action
}
fn form(
    ui: &mut egui::Ui,
    phase: Phase,
    message: &str,
    gap: f32,
    ink: egui::Color32,
    paper: egui::Color32,
    soft: egui::Color32,
) -> Option<Action> {
    let mut action = None;
    ui.spacing_mut().item_spacing.y = 10.;
    let width = ui.available_width().min(372.);
    ui.set_max_width(width);
    ui.add_space(42.);
    ui.label(RichText::new("Goldy").color(ink).size(25.).strong());
    ui.add_space(gap);
    // Match the on-device assistant’s radial dial. It is static
    // here and never suggests that a microphone is active.
    let size = width.min(160.);
    let (bounds, _) = ui.allocate_exact_size(vec2(size, size), egui::Sense::hover());
    let c = bounds.center();
    for tick in 0..60 {
        let v = egui::Vec2::angled(tick as f32 * std::f32::consts::TAU / 60.);
        let r = size * 0.49;
        let length = if tick % 5 == 0 { 11. } else { 4. };
        ui.painter().line_segment(
            [c + v * r, c + v * (r - length)],
            egui::Stroke::new(1.3, ink),
        );
    }
    ui.painter().circle_filled(c, size * 0.32, ink);
    for (i, h) in [12., 24., 44., 30., 16.].iter().enumerate() {
        let rect = egui::Rect::from_center_size(c + vec2((i as f32 - 2.) * 9., 0.), vec2(5., *h));
        ui.painter().rect_filled(rect, 3., paper);
    }
    ui.add_space(22.);
    let (heading, body) = match phase {
        Phase::Checking => ("Just a moment", "Checking this device for your account…"),
        Phase::Exchange => (
            "Verifying your account",
            "Goldy is finishing sign-in securely.",
        ),
        Phase::Browser => (
            "Finish in your browser",
            "Choose a Google account. When prompted, return to Goldy Rust.",
        ),
        Phase::Problem => (
            "Try again",
            "Retry the saved session or remove the saved sign-in from this phone.",
        ),
        _ => (
            "Welcome to Goldy",
            "Sign in to keep your progress separate on this phone, or explore the local tools offline.",
        ),
    };
    ui.label(RichText::new(heading).size(28.).strong().color(ink));
    ui.label(RichText::new(body).size(16.).color(soft));
    if !message.is_empty() {
        ui.label(RichText::new(message).size(16.).color(ink).strong());
    }
    ui.add_space(20.);
    let mut offer = |label: &str, choice: Action, primary: bool| {
        let text = RichText::new(label)
            .size(16.)
            .strong()
            .color(if primary { paper } else { ink });
        let button = Button::new(text)
            .fill(if primary { ink } else { paper })
            .stroke(egui::Stroke::new(1., if primary { ink } else { soft }))
            .corner_radius(26.);
        if ui.add_sized(vec2(width, 54.), button).clicked() {
            action = Some(choice);
        }
    };
    match phase {
        Phase::Welcome => {
            offer("Continue with Google", Action::Begin, true);
            offer("Use offline", Action::Guest, false);
        }
        Phase::Browser | Phase::Exchange => offer("Cancel sign-in", Action::Cancel, false),
        Phase::Problem => {
            offer("Retry", Action::Retry, true);
            offer("Use offline for now", Action::Guest, false);
            offer("Remove saved sign-in", Action::Forget, false);
        }
        Phase::Checking => {
            ui.spinner();
        }
        _ => (),
    }
    ui.add_space(22.);
    ui.label(RichText::new("Private voice checks stay on this phone. Google sign-in opens your browser and uses Supabase.").size(14.).color(soft));
    ui.add_space(52.);
    action
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn start_and_return_require_an_explicit_user_action() {
        for phase in [
            Phase::Checking,
            Phase::Welcome,
            Phase::Browser,
            Phase::Exchange,
            Phase::Problem,
            Phase::Offline,
            Phase::Member,
        ] {
            let ctx = egui::Context::default();
            let _ = ctx.run(Default::default(), |ctx| {
                assert!(show(ctx, phase, "").is_none())
            });
        }
    }
}
