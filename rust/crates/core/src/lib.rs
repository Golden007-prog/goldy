//! Only a user's explicit input enters the command path. Neither a serialized flag
//! nor an assistant response can mint voice authorization.
#![forbid(unsafe_code)]

pub use goldy_assistant as assistant;
pub use goldy_cursor as cursor;
pub use goldy_voice as voice;
pub mod audio;
pub mod catalog;
pub mod draft;
pub mod exercises;
pub mod policy;
mod protocol;
use assistant::{Kind, Safety, Session, State};
pub use protocol::dispatch_json;
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};

pub const VERSION: &str = env!("GOLDY_MARKETING_VERSION");
pub const MAX_INPUT: usize = 2048;
pub const MAX_REQUEST: usize = 256 * 1024;
pub fn build_number() -> u32 {
    include_str!("../../../../release.xcconfig")
        .lines()
        .find_map(|line| line.strip_prefix("CURRENT_PROJECT_VERSION = "))
        .and_then(|v| v.parse().ok())
        .expect("invalid release.xcconfig")
}

#[derive(Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Account {
    pub assistant: State,
    #[serde(default)]
    pub cursor: policy::Preferences,
    #[serde(default)]
    pub drafts: draft::Drafts,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Response {
    pub kind: String,
    pub text: String,
    pub language: String,
    // Proposals only. Native applications must enforce consent and fresh target checks.
    pub proposals: Value,
}

impl Response {
    pub fn local(kind: &str, message: &str) -> Self {
        Self {
            kind: kind.into(),
            text: message.into(),
            language: "en-IN".into(),
            proposals: json!([]),
        }
    }
}

/// Snapshots exclude pending turns, wake authority and practice data.
pub struct Goldy {
    pub account: Account,
    voice: audio::Turn,
    practice: Option<cursor::Practice>,
    last_request: u64,
}

impl Goldy {
    pub fn new(owner: &str) -> Result<Self, &'static str> {
        if owner.trim().is_empty() || owner.len() > 256 || owner.chars().any(char::is_control) {
            return Err("Sign in before starting a session.");
        }
        Ok(Self {
            account: Account {
                assistant: State::new(owner),
                cursor: Default::default(),
                drafts: Default::default(),
            },
            voice: Default::default(),
            practice: None,
            last_request: 0,
        })
    }

    pub fn owner(&self) -> &str {
        &self.account.assistant.account
    }

    pub fn snapshot(&self) -> Result<String, &'static str> {
        serde_json::to_string(&self.account).map_err(|_| "Cannot save settings.")
    }

    pub fn restore(owner: &str, serialized: &str) -> Result<Self, &'static str> {
        let mut session = Self::new(owner)?;
        if serialized.len() > MAX_REQUEST {
            return Err("Saved data is too large.");
        }
        let mut account: Account =
            serde_json::from_str(serialized).map_err(|_| "Cannot read saved data.")?;
        if account.assistant.account != owner
            || !account.assistant.valid()
            || !account.drafts.valid()
        {
            return Err("Invalid account data.");
        }
        account.assistant.settings.listening = false;
        session.account = account;
        Ok(session)
    }

    pub fn stop(&mut self) {
        self.voice.cancel();
        self.practice = None;
        self.account.assistant.settings.listening = false;
    }

    pub fn practice(&mut self, text: &str, now_ms: u64) -> cursor::Lesson {
        let owner = self.owner().to_owned();
        let session = self
            .practice
            .get_or_insert_with(|| cursor::Practice::new(&owner));
        self.last_request = self.last_request.saturating_add(1);
        let step = session.step(&owner, self.last_request, text, now_ms);
        if matches!(assistant::preflight(text), Safety::Stop) {
            self.stop();
        }
        step
    }

    pub fn leave_practice(&mut self) {
        self.practice = None;
    }

    pub fn typed(&mut self, input: &str, now_ms: i64, offset_minutes: i32) -> Response {
        self.voice.cancel();
        let session = Session::typed(self.owner(), now_ms, offset_minutes);
        self.process(&session, input)
    }

    fn process(&mut self, session: &Session, input: &str) -> Response {
        if input.is_empty() || input.chars().count() > MAX_INPUT {
            return Response::local("clarify", "Please use one short request.");
        }
        match assistant::preflight(input) {
            Safety::Stop => {
                self.stop();
                return Response::local("stopped", "Listening and replies paused.");
            }
            Safety::Block => return Response::local("blocked", policy::MANUAL),
            Safety::Allow => {}
        }
        let answer = assistant::handle(&mut self.account.assistant, session, input);
        let kind = match answer.kind {
            Kind::Answer => "answer",
            Kind::Updated => "updated",
            Kind::Intent => "intent",
            Kind::Blocked => "blocked",
            Kind::Stopped => "stopped",
            Kind::Clarify => "clarify",
            Kind::Unhandled => "unhandled",
        };
        if kind == "stopped" {
            self.stop();
        }
        Response {
            kind: kind.into(),
            text: assistant::redact_otp(&answer.text),
            language: answer.language,
            proposals: if kind == "intent" {
                serde_json::to_value(&answer.actions).unwrap_or_else(|_| json!([]))
            } else {
                json!([])
            },
        }
    }
}
