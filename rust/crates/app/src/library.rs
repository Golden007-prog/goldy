//! Interactive, local-only surfaces for plans, study previews and workshop exercises.
use super::*;
use cursor::workshop::{Topic, Workshop};

impl Client {
    pub(super) fn library(&mut self, ui: &mut egui::Ui) {
        ui.heading("Study library");
        ui.label("Choose a subject to see a question and make an editable note.");
        ui.add_sized(
            [ui.available_width(), 50.],
            egui::TextEdit::singleline(&mut self.filter)
                .margin(egui::Margin::symmetric(12, 14))
                .hint_text("Search topics"),
        );
        let matches: Vec<_> = if self.filter.trim().is_empty() {
            catalog::topics().iter().take(24).collect()
        } else {
            catalog::search_topics(&self.filter)
        };
        if matches.is_empty() {
            ui.label("Try a shorter subject name.");
        }
        for topic in matches.into_iter().take(50) {
            ui.add_space(10.);
            ui.label(RichText::new(topic.name).strong());
            ui.label(topic.question);
            if row(ui, "Write a note").clicked() {
                self.draft = format!("{}\n\n{}\n", topic.name, topic.question);
                self.change_page(DRAFTS);
            }
        }
    }
    pub(super) fn workshop(&mut self, ui: &mut egui::Ui) {
        ui.heading("Everyday practice");
        ui.label("Fictional examples only. No messages, purchases or uploads.");
        ui.horizontal_wrapped(|ui| {
            for topic in Topic::ALL {
                if ui
                    .selectable_label(self.workshop.board().topic == topic, topic.title())
                    .clicked()
                {
                    self.workshop = Workshop::new(topic);
                }
            }
        });
        let board = self.workshop.board();
        ui.add_space(12.);
        ui.heading(board.title);
        ui.label(format!("{} of {} steps", board.step, board.total));
        ui.label(board.hint);
        if let Some(sentence) = board.sentence {
            ui.label(sentence);
        }
        if let Some(offers) = board.offers {
            for offer in offers {
                ui.label(format!("Total including delivery   ₹{}", offer.total()));
            }
        }
        if let Some(comparison) = board.comparison {
            ui.label(comparison);
        }
        if !board.draft.is_empty() {
            ui.label(RichText::new(board.draft).strong());
        }
        if let Some(preview) = board.preview {
            ui.label(preview);
        }
        if let Some(next) = board.next {
            if row(ui, next).clicked() {
                self.workshop.request(next);
            }
        } else if row(ui, "Restart exercise").clicked() {
            self.workshop = Workshop::new(board.topic);
        }
        if row(ui, "Cursor practice").clicked() {
            self.change_page(PRACTICE);
        }
    }
    pub(super) fn progress(&mut self, ui: &mut egui::Ui) {
        let state = &self.session.account.assistant.life;
        ui.heading("Today");
        for (title, amount) in [
            "Reading",
            "Workouts",
            "Savings",
            "Skills",
            "Tasks",
            "Water",
            "Focus",
            "Active days",
        ]
        .iter()
        .zip(state.progress())
        {
            ui.label(*title);
            ui.add(egui::ProgressBar::new(f32::from(amount) / 100.).show_percentage());
        }
        if !state.tasks.is_empty() {
            ui.heading("To do");
            for task in &state.tasks {
                ui.label(format!(
                    "{}  {}",
                    if task.done { "Done" } else { "Open" },
                    task.title
                ));
            }
        }
        for week in &state.weeks {
            ui.separator();
            ui.label(week.summary());
        }
        if row(ui, "Choose a routine").clicked() {
            self.change_page(GOALS);
        }
    }
}

impl Client {
    pub(super) fn phrasebook(&mut self, ui: &mut egui::Ui) {
        ui.heading("Travel phrases");
        ui.label("Show these phrases to someone nearby.");
        let books = catalog::phrasebooks();
        egui::ComboBox::from_id_salt("travel language")
            .selected_text(books[self.travel].locale)
            .show_ui(ui, |ui| {
                for (i, book) in books.iter().enumerate() {
                    let name = catalog::languages()
                        .iter()
                        .find(|l| l.id == book.locale)
                        .map_or(book.locale, |l| l.name);
                    ui.selectable_value(&mut self.travel, i, name);
                }
            });
        if let Some(source) = books.iter().find(|b| b.locale == "en-IN") {
            for (i, phrase) in books[self.travel].phrases.iter().enumerate() {
                ui.separator();
                ui.label(source.phrases[i]);
                ui.label(RichText::new(*phrase).size(22.).strong());
            }
        }
    }
}
