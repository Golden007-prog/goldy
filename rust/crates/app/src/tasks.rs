//! Offline two-control practice. We retain only the current page and bounded
//! command vocabulary, never a recording, proposed phone action or raw transcript.
use super::*;
use goldy_core::exercises::{self, Frame, GROUPS, Page, TOTAL};

const PAGE: usize = 8;
const MAX_CMDS: usize = 48;

#[derive(Default)]
pub(super) struct Explorer {
    group: Option<usize>,
    search: String,
    offset: usize,
    results: Option<Page>,
    frame: Option<Frame>,
    commands: Vec<String>,
    deadline: Option<u64>,
    reset_scroll: bool,
}

impl Explorer {
    pub fn playing(&self) -> bool {
        self.frame.is_some()
    }

    pub fn take_scroll_reset(&mut self) -> bool {
        std::mem::take(&mut self.reset_scroll)
    }

    fn list(&mut self, offset: usize) {
        self.offset = offset;
        self.results = Some(exercises::browse(&self.search, self.group, offset, PAGE));
        self.reset_scroll = true;
    }

    fn leave(&mut self) {
        self.frame = None;
        self.commands.clear();
        self.deadline = None;
        self.reset_scroll = true;
    }

    pub(super) fn begin(&mut self, id: usize) {
        self.leave();
        self.frame = exercises::play(id, &[]);
    }

    fn step(&mut self, command: &str, now: u64) -> bool {
        let Some(frame) = &self.frame else {
            return false;
        };
        let id = frame.card.id;
        if command.eq_ignore_ascii_case("start over") {
            self.begin(id);
            return true;
        }
        if self.commands.len() >= MAX_CMDS {
            self.leave();
            return false;
        }
        self.commands.push(command.to_owned());
        let Some(next) = exercises::play(id, &self.commands) else {
            self.leave();
            return false;
        };
        self.deadline = (next.choosing || next.target.is_some())
            .then_some(now.saturating_add(cursor::LIFETIME_MS));
        self.frame = Some(next);
        self.reset_scroll = command != "Expire";
        true
    }

    fn expire(&mut self, now: u64) {
        if self.deadline.is_some_and(|d| d <= now) {
            self.step("Expire", now);
        }
    }
}

impl Client {
    pub(super) fn submit_task(&mut self, text: &str) {
        if self.tasks.playing() && text.trim().is_empty() {
            return;
        }
        let decision = goldy_core::policy::decision(text);
        if decision == "stop" {
            self.stop();
            return;
        }
        self.message.clear();
        self.selection = None;
        if self.tasks.playing() {
            let now = self.now();
            self.tasks.expire(now);
            if !self.tasks.step(exercises::canonical(text), now) {
                self.message = "Practice ended. Pick a task to begin again.".into();
            }
            if self.tasks.frame.as_ref().is_some_and(|s| s.stopped) {
                self.stop();
            }
        } else {
            let text = text.trim();
            if text.chars().count() > 80 || text.chars().any(char::is_control) {
                self.message = "Search with up to 80 letters or enter a task number.".into();
                self.tasks.reset_scroll = true;
                return;
            }
            let digits = text.strip_prefix('#').unwrap_or(text);
            self.tasks.search = if !digits.is_empty() && digits.bytes().all(|b| b.is_ascii_digit())
            {
                // An exact ID only ever looks up a local catalog pair. Never store arbitrary digit strings.
                let Some(id) = digits
                    .parse::<usize>()
                    .ok()
                    .filter(|id| (1..=TOTAL).contains(id))
                else {
                    self.tasks.search = "#0".into();
                    self.tasks.group = None;
                    self.tasks.list(0);
                    return;
                };
                format!("#{id}")
            } else if decision == "blocked" && !text.is_empty() {
                self.message = "Use a topic or a routine without private details.".into();
                self.tasks.reset_scroll = true;
                return;
            } else {
                text.to_owned()
            };
            if self.tasks.search.starts_with('#') {
                self.tasks.group = None;
            }
            self.tasks.list(0);
        }
    }

    pub(super) fn explore(&mut self, ui: &mut egui::Ui) {
        let now = self.now();
        self.tasks.expire(now);
        #[cfg(target_os = "android")]
        let editing = self.editor.as_ref().is_some_and(editor::Editor::is_open);
        #[cfg(not(target_os = "android"))]
        let editing = false;
        if self.tasks.deadline.is_some()
            && !editing
            && ui.input(|i| !i.focused || i.key_pressed(egui::Key::Escape))
        {
            self.tasks.step("Expire", now);
        }
        if let Some(deadline) = self.tasks.deadline {
            ui.ctx()
                .request_repaint_after(Duration::from_millis(deadline.saturating_sub(now)));
        }
        if let Some(frame) = &self.tasks.frame {
            match board(ui, frame, self.session.account.cursor.large) {
                Some("back") => {
                    self.message.clear();
                    self.query.clear();
                    self.tasks.leave();
                }
                Some(cmd) => {
                    self.query.clear();
                    self.submit_task(cmd);
                }
                None => (),
            }
        } else {
            self.search_tasks(ui);
        }
    }

    fn search_tasks(&mut self, ui: &mut egui::Ui) {
        ui.horizontal(|ui| {
            ui.label(RichText::new("Explore tasks").size(25.).strong());
            ui.with_layout(egui::Layout::right_to_left(Align::Center), |ui| {
                if ui
                    .add_sized([72., 48.], Button::new("Back").corner_radius(14))
                    .clicked()
                {
                    self.change_page(PRACTICE);
                }
            });
        });
        if self.page != TASKS {
            return;
        }
        ui.label("Choose a pair to practice offline. Nothing is sent.");
        let mut group = self.tasks.group;
        let filtered = group.is_some() || !self.tasks.search.is_empty();
        ui.horizontal(|ui| {
            let width = ui.available_width() - if filtered { 76. } else { 114. };
            egui::ComboBox::from_id_salt("task-group")
                .width(width)
                .truncate()
                .selected_text(group.map_or("All groups", |i| GROUPS[i]))
                .show_ui(ui, |ui| {
                    ui.selectable_value(&mut group, None, "All groups");
                    for (i, name) in GROUPS.iter().enumerate() {
                        ui.selectable_value(&mut group, Some(i), *name);
                    }
                });
            if filtered && ui.add_sized([68., 48.], Button::new("Clear")).clicked() {
                self.tasks = Explorer::default();
                self.query.clear();
                self.message.clear();
                group = None;
            } else if !filtered
                && ui
                    .add_sized([106., 48.], Button::new("Pick for me").corner_radius(14))
                    .clicked()
            {
                // The clock gives variety without storing or transmitting any activity history.
                let id = (unix_ms() as usize % TOTAL) + 1;
                self.message.clear();
                self.query.clear();
                self.tasks.begin(id);
            }
        });
        if self.tasks.playing() {
            return;
        }
        if group != self.tasks.group || self.tasks.results.is_none() {
            self.tasks.group = group;
            self.tasks.list(0);
        }
        let Some(page) = self.tasks.results.as_ref() else {
            return;
        };
        if page.items.is_empty() {
            ui.add_space(18.);
            ui.heading("No tasks found");
            ui.label(format!(
                "Try a shorter search, another group or a task number from 1 to {TOTAL}."
            ));
            return;
        }
        let start = self.tasks.offset;
        let end = start + page.items.len();
        let result_count = page.total;
        let mut offset = start;
        ui.horizontal(|ui| {
            if ui
                .add_enabled(start > 0, Button::new("Prev").min_size(vec2(55., 48.)))
                .clicked()
            {
                offset = start.saturating_sub(PAGE);
            }

            let total = if result_count < 1000 {
                result_count.to_string()
            } else {
                format!("{},{:03}", result_count / 1000, result_count % 1000)
            };
            ui.add_sized(
                [ui.available_width() - 63., 48.],
                egui::Label::new(
                    RichText::new(format!("{}–{} of {total}", start + 1, end)).size(14.),
                )
                .wrap(),
            );
            ui.with_layout(egui::Layout::right_to_left(Align::Center), |ui| {
                if ui
                    .add_enabled(
                        end < result_count,
                        Button::new("Next").min_size(vec2(55., 48.)),
                    )
                    .clicked()
                {
                    offset = end;
                }
            });
        });
        if offset != start {
            self.tasks.list(offset);
            return;
        }
        for card in &page.items {
            if task_card(ui, card).clicked() {
                self.message.clear();
                self.query.clear();
                self.tasks.begin(card.id);
                break;
            }
        }
    }
}

fn task_card(ui: &mut egui::Ui, card: &exercises::Card) -> egui::Response {
    let mut text = egui::text::LayoutJob::default();
    let ink = ui.visuals().text_color();
    text.append(
        &format!(
            "#{}   ·   {}   ·   {}\n",
            card.id, GROUPS[card.group], card.kind
        ),
        0.,
        egui::TextFormat::simple(egui::FontId::proportional(13.), ink.gamma_multiply(0.82)),
    );
    text.append(
        &card.title,
        0.,
        egui::TextFormat::simple(egui::FontId::proportional(17.), ink),
    );
    let hit = ui
        .scope(|ui| {
            ui.spacing_mut().button_padding = vec2(14., 10.);
            ui.add(
                Button::new(text)
                    .right_text("  ")
                    .wrap()
                    .min_size(vec2(ui.available_width(), 68.))
                    .corner_radius(14),
            )
        })
        .inner;
    let tip = hit.rect.right_center() - vec2(16., 0.);
    for dy in [-5., 5.] {
        ui.painter()
            .line_segment([tip - vec2(5., dy), tip], Stroke::new(1.6, ink));
    }
    hit
}

fn board(ui: &mut egui::Ui, frame: &Frame, large: bool) -> Option<&'static str> {
    let mut command = None;
    ui.horizontal(|ui| {
        if ui.button("All tasks").clicked() {
            command = Some("back");
        }
        ui.label(format!("#{}", frame.card.id));
        ui.with_layout(egui::Layout::right_to_left(Align::Center), |ui| {
            if ui.button("Restart").clicked() {
                command = Some("Start over");
            }
        });
    });
    ui.label(RichText::new(&frame.card.kind).size(23.).strong());
    if !frame.output.is_empty() && !frame.choosing && frame.target.is_none() {
        ui.label(&frame.feedback);
        egui::Frame::new()
            .inner_margin(16)
            .corner_radius(14)
            .fill(ui.visuals().extreme_bg_color)
            .show(ui, |ui| {
                ui.set_min_width(ui.available_width());
                let content = frame
                    .output
                    .split_once('\n')
                    .map_or(frame.output.as_str(), |(_, body)| body);
                ui.label(content);
            });
        if frame.paused {
            if row(ui, "Resume").clicked() {
                command = Some("Resume");
            }
        } else {
            if row(ui, "Undo").clicked() {
                command = Some("Undo");
            }
            if row(ui, "I’ll take over").clicked() {
                command = Some("I’ll take over");
            }
        }
        return command;
    }
    ui.label("Choose a suggestion or type a command.");
    let width = ui.available_width();
    let inset = (width * 0.15).min(64.);
    let ink = ui.visuals().text_color();
    for (i, title) in [&frame.card.left, &frame.card.right]
        .into_iter()
        .enumerate()
    {
        let active = frame.target == Some(i);
        let label = if frame.choosing {
            format!("{}   {title}", i + 1)
        } else {
            title.clone()
        };
        let button = Button::new(label)
            .wrap()
            .min_size(vec2(width - inset, 56.))
            .corner_radius(14)
            .stroke(Stroke::new(if active { 2. } else { 0. }, ink));
        let hit = ui
            .horizontal(|ui| {
                if i == 1 {
                    ui.add_space(inset);
                }
                ui.allocate_ui(vec2(width - inset, 56.), |ui| {
                    ui.spacing_mut().button_padding = vec2(29., 9.);
                    ui.add_enabled(!frame.paused, button)
                })
                .inner
            })
            .inner;
        if active {
            let center = hit.rect.left_center() + vec2(17., 0.);
            let radius = if large { 11. } else { 8. };
            ui.painter().circle_filled(center, radius, ink);
            ui.painter()
                .circle_filled(center, radius * 0.44, ui.visuals().panel_fill);
        }
        if hit.clicked() {
            command = Some(if i == 0 {
                "the first one"
            } else {
                "the second one"
            });
        }
    }
    ui.add_space(4.);
    ui.label(RichText::new(&frame.feedback).strong());
    if !frame.next.is_empty() {
        let suggest = Button::new(
            RichText::new(format!("Try “{}”", frame.next)).color(ui.visuals().panel_fill),
        )
        .wrap()
        .min_size(vec2(width, 50.))
        .fill(ink)
        .corner_radius(14);
        if ui.add_sized([width, 50.], suggest).clicked() {
            return Some(exercises::canonical(&frame.next));
        }
    }
    if !frame.paused {
        ui.horizontal_wrapped(|ui| {
            let w = if frame.target.is_some() {
                (width - 8.) * 0.5
            } else {
                width
            };
            if ui
                .add_sized([w, 48.], Button::new("I’ll take over").corner_radius(14))
                .clicked()
            {
                command = Some("I’ll take over");
            }
            if frame.target.is_some()
                && ui
                    .add_sized([w, 48.], Button::new("Explain").corner_radius(14))
                    .clicked()
            {
                command = Some("What does this do?");
            }
        });
    }
    if let Some(i) = frame.opened {
        ui.separator();
        ui.label(if i == 0 {
            &frame.left_detail
        } else {
            &frame.right_detail
        });
    }
    command
}

#[cfg(test)]
mod tests;
