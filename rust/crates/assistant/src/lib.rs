//! Goldy's offline command engine. No network, microphone, app launch or account storage.
//! One host-owned State per account. Persist the snapshot only after a complete successful request.
//! Platform actions are proposals; the native host must check availability, consent and freshness.
#![forbid(unsafe_code)]
use serde::{Deserialize, Serialize};

macro_rules! pattern {
    ($pattern:expr) => {{
        static RE: std::sync::LazyLock<regex::Regex> = std::sync::LazyLock::new(|| {
            regex::Regex::new($pattern).expect("static request grammar")
        });
        &*RE
    }};
}

mod actions;
pub mod alerts;
pub mod catalog;
pub mod clock;
pub mod coach;
pub mod conversation;
pub mod goals;
mod language;
pub mod life;
pub mod math;
pub mod plans;
pub mod practice;
mod router;
mod safety;
pub mod shortcuts;
pub mod streaks;
pub use language::reply_language;
pub use life::LifeState;
pub use router::handle;
pub use safety::{PAYMENT_GUARD_STOP, Safety, preflight, redact_otp, sensitive_label, strip_wake};

/// Created only at the input boundary. Not deserializable from a user request.
#[derive(Clone, Debug)]
pub struct Session {
    account: String,
    now_ms: i64,
    utc_offset_minutes: i32,
    zone: Option<chrono_tz::Tz>,
    voice: bool,
}
impl Session {
    pub fn typed(account: &str, now_ms: i64, utc_offset_minutes: i32) -> Self {
        Self {
            account: account.to_owned(),
            now_ms,
            utc_offset_minutes,
            zone: None,
            voice: false,
        }
    }
    /// Call only after final transcription and the independent full command gate.
    /// A wake, stop match, draft, or rehearsal must never reach this entry point.
    pub fn verified_voice(account: &str, now_ms: i64, utc_offset_minutes: i32) -> Self {
        Self {
            voice: true,
            ..Self::typed(account, now_ms, utc_offset_minutes)
        }
    }
    /// Use an IANA time zone to resolve future clock changes for local reminders.
    pub fn with_zone(mut self, zone: &str) -> Option<Self> {
        self.zone = Some(zone.parse().ok()?);
        Some(self)
    }
    pub fn is_voice(&self) -> bool {
        self.voice
    }
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default, deny_unknown_fields)]
pub struct Settings {
    pub language: String,
    pub dark_mode: bool,
    pub alert_rules: Vec<alerts::Rule>,
    /// A persisted preference cannot resume listening on its own.
    #[serde(skip)]
    pub listening: bool,
}
impl Default for Settings {
    fn default() -> Self {
        Self {
            language: "en-IN".into(),
            dark_mode: true,
            listening: false,
            alert_rules: vec![],
        }
    }
}
#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct State {
    pub account: String,
    #[serde(default)]
    pub settings: Settings,
    #[serde(default)]
    pub life: LifeState,
}
impl State {
    pub fn new(account: &str) -> Self {
        Self {
            account: account.to_owned(),
            ..Self::default()
        }
    }
    pub fn valid(&self) -> bool {
        !self.account.trim().is_empty()
            && self.account.len() <= 256
            && !self.account.chars().any(char::is_control)
            && language::valid_locale(&self.settings.language)
            && self.life.valid()
            && self.settings.alert_rules.len() <= 256
            && self
                .settings
                .alert_rules
                .iter()
                .all(alerts::Rule::supported)
    }
    /// Recompute daily progress and any running focus block after restoring a local account.
    pub fn refresh(&mut self, session: &Session) -> bool {
        let Some(now) = clock::Clock::new(session) else {
            return false;
        };
        if self.account != session.account || !self.valid() {
            return false;
        }
        self.life.refresh(&now);
        true
    }
    pub fn restore(account: &str, serialized: &str) -> Option<Self> {
        if serialized.len() > 256 * 1024 {
            return None;
        }
        let value: Self = serde_json::from_str(serialized).ok()?;
        (value.account == account && value.valid()).then_some(value)
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Kind {
    Answer,
    Updated,
    Intent,
    Blocked,
    Stopped,
    Clarify,
    Unhandled,
}

/// Outbound requests only. There is intentionally no execute-string, send, call or tap variant.
#[derive(Clone, Debug, PartialEq, Eq, Serialize)]
#[serde(tag = "kind", rename_all = "snake_case")]
pub enum Action {
    Navigate { route: String },
    OpenApp { package: String, name: String },
    Dial { number: String },
    Timer { seconds: u32 },
    Alarm { hour: u8, minute: u8 },
    Device { operation: String },
    Reminder { title: String, due_ms: i64 },
    Preview { title: String, text: String },
    Search { provider: String, query: String },
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize)]
pub struct Reply {
    pub kind: Kind,
    pub text: String,
    pub language: String,
    pub actions: Vec<Action>,
}
