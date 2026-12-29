//! Pure request and result processing for Goldy's existing Supabase functions.
//! No user identity, quota reservation, model credential or execution authority
//! can be supplied through these JSON contracts.
use goldy_assistant::{self as assistant, catalog};
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};

pub mod boundaries;
mod documents;
pub mod goals;
pub mod media;
mod practice;
mod text;

pub use goals::{Companion, Goal, Starter};
pub use media::{Chat, Plan, Translation};
pub use practice::{Practice, Tool};
pub use text::Locale;

#[derive(Serialize)]
#[serde(untagged)]
pub enum Request {
    Assistant(Chat),
    Translate(Translation),
    Plan(Plan),
    Starter(Starter),
    Practice(Practice),
    Companion(Companion),
}

impl Request {
    pub fn route(&self) -> &'static str {
        match self {
            Self::Assistant(_) => "skydive-router",
            Self::Translate(_) | Self::Plan(_) => "media-doc-worker",
            Self::Starter(_) => "goal-starter",
            Self::Practice(_) => "goal-practice",
            Self::Companion(_) => "goal-companion",
        }
    }

    /// Only these legacy functions reject an invalid/anonymous user before
    /// their user-scoped quota call. No default/demo identities in the relay.
    pub fn can_forward(&self) -> bool {
        matches!(
            self,
            Self::Starter(_) | Self::Practice(_) | Self::Companion(_)
        )
    }

    /// Project a successful Edge result onto the exact mobile response schema.
    /// Bind every response to the original validated request.
    pub fn response(&self, result: &Value) -> Option<Value> {
        if !result.is_object()
            || result.get("error").is_some()
            || result.to_string().len() > 4_000_000
        {
            return None;
        }
        match self {
            Self::Assistant(q) => q.response(result),
            Self::Translate(q) => q.response(result),
            Self::Plan(q) => q.response(result),
            Self::Starter(q) => q.response(result),
            Self::Practice(q) => q.response(result),
            Self::Companion(q) => q.response(result),
        }
    }
}

/// Offline contract check. Apply [Request::can_forward] separately at a network boundary.
pub fn validate_request(name: &str, body: &Value) -> Option<Request> {
    let object = body.as_object()?;
    if object.is_empty()
        || object
            .values()
            .any(|v| !matches!(v, Value::String(_) | Value::Bool(_) | Value::Number(_)))
        || body.to_string().len() > if name == "goal-practice" { 512 } else { 8192 }
    {
        return None;
    }
    match (name, body.get("action").and_then(Value::as_str)) {
        ("skydive-router", Some("assistant_chat")) => Chat::parse(body).map(Request::Assistant),
        ("media-doc-worker", Some("karaoke_prepare")) => {
            Translation::parse(body).map(Request::Translate)
        }
        ("media-doc-worker", Some("cowork_execute")) => Plan::parse(body).map(Request::Plan),
        ("goal-starter", None) => Starter::parse(body).map(Request::Starter),
        ("goal-practice", None) => Practice::parse(body).map(Request::Practice),
        ("goal-companion", None) => Companion::parse(body).map(Request::Companion),
        _ => None,
    }
}

pub fn approved(name: &str, body: &Value) -> bool {
    validate_request(name, body).is_some_and(|request| request.can_forward())
}

pub fn validate_response(name: &str, body: &Value, result: &Value) -> Option<Value> {
    validate_request(name, body)?.response(result)
}

fn parse<T: serde::de::DeserializeOwned>(v: &Value) -> Option<T> {
    serde_json::from_value(v.clone()).ok()
}

fn routine(id: u16) -> Option<&'static catalog::Routine> {
    catalog::routines().get(usize::from(id))
}

#[cfg(test)]
mod tests;
