//! Local-only writing with bounded, reversible edits. No send, share or publish method.
use crate::assistant;
use serde::{Deserialize, Serialize};

#[derive(Default, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Drafts {
    text: String,
    #[serde(skip)]
    undo: Option<String>,
    #[serde(skip)]
    redo: Option<String>,
}

impl Drafts {
    pub fn text(&self) -> &str {
        &self.text
    }
    pub fn valid(&self) -> bool {
        allowed(&self.text)
    }
    pub fn replace(&mut self, expected: &str, text: &str) -> bool {
        if self.text != expected || !allowed(text) {
            return false;
        }
        self.undo = Some(std::mem::replace(&mut self.text, text.to_string()));
        self.redo = None;
        true
    }
    pub fn undo(&mut self) -> bool {
        if let Some(before) = self.undo.take() {
            self.redo = Some(std::mem::replace(&mut self.text, before));
            true
        } else {
            false
        }
    }
    pub fn redo(&mut self) -> bool {
        if let Some(after) = self.redo.take() {
            self.undo = Some(std::mem::replace(&mut self.text, after));
            true
        } else {
            false
        }
    }
}

fn allowed(text: &str) -> bool {
    text.len() <= 4096
        && !text.chars().any(|c| c.is_control() && c != '\n')
        && assistant::redact_otp(text) == text
        && !matches!(assistant::preflight(text), assistant::Safety::Block)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn protects_manual_edits_and_codes() {
        let mut drafts = Drafts::default();
        assert!(drafts.replace("", "I will arrive at six."));
        assert!(!drafts.replace("", "wrong field"));
        assert!(!drafts.replace(drafts.text().to_owned().as_str(), "OTP 123456"));
        assert!(drafts.undo());
        assert!(drafts.redo());
        assert_eq!(drafts.text(), "I will arrive at six.");
    }
}
