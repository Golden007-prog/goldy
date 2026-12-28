//! A user-authored question requires a second, explicit confirmation.
//! No audio, clipboard, past messages, draft or screen data is available here.
use super::{Client, HOME, OWNER, egui, row};
use goldy_core::policy;

#[derive(Default)]
pub(super) enum Question {
    #[default]
    Idle,
    Offer(String),
    Confirmed(String),
    Waiting,
}
impl Question {
    pub fn offer(text: &str, owner: &str, page: usize) -> Self {
        if owner == OWNER
            || page != HOME
            || !(1..=1024).contains(&text.len())
            || policy::decision(text) != "allow"
            || text.contains(['\n', '\r'])
        {
            return Self::Idle;
        }
        Self::Offer(text.to_owned())
    }
    fn confirm(&mut self) {
        if let Self::Offer(s) = std::mem::take(self) {
            *self = Self::Confirmed(s);
        }
    }
    #[cfg(any(target_os = "android", test))]
    pub fn take(&mut self) -> Option<String> {
        if matches!(self, Self::Confirmed(_))
            && let Self::Confirmed(s) = std::mem::replace(self, Self::Waiting)
        {
            return Some(s);
        }
        None
    }
}
impl Client {
    pub(super) fn question_ui(&mut self, ui: &mut egui::Ui) {
        match &self.question {
            Question::Offer(value) => {
                ui.label(egui::RichText::new("Ask Goldy online?").strong().size(19.));
                ui.label(value);
                ui.label("Send only this question to Goldy’s online assistant using your account. The reply is text only.");
                if row(ui, "Ask online").clicked() {
                    self.question.confirm();
                }
                if row(ui, "Keep offline").clicked() {
                    self.question = Question::Idle;
                }
                ui.add_space(14.);
            }
            Question::Confirmed(_) | Question::Waiting => {
                ui.label("Waiting for an answer…");
                if row(ui, "Cancel").clicked() {
                    self.question = Question::Idle;
                }
                ui.add_space(14.);
            }
            Question::Idle => (),
        }
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn consent_is_one_use_scoped_to_home_and_cancelled_on_navigation() {
        let mut app = Client::for_owner(None, "sample");
        app.question = Question::offer("How do tides work?", "sample", HOME);
        assert!(app.question.take().is_none());
        app.question.confirm();
        assert_eq!(app.question.take().as_deref(), Some("How do tides work?"));
        assert!(app.question.take().is_none());
        app.change_page(crate::PRACTICE);
        assert!(matches!(app.question, Question::Idle));
        for (text, owner, page) in [
            ("What is light?", OWNER, HOME),
            ("What is light?", "sample", crate::VOICE),
            ("Tap pay", "sample", HOME),
            ("Goldy stop", "sample", HOME),
            ("OTP 123456", "sample", HOME),
        ] {
            assert!(matches!(Question::offer(text, owner, page), Question::Idle));
        }
    }
}
