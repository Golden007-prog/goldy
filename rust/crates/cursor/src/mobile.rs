//! Private, synchronous native policy adapter. The general JSON dispatcher has
//! no operation for this request. A response is a proposal, never a voice ticket,
//! permission or OS action. The caller rechecks its live nodes before dispatch.
use crate::{
    App, Appearance, Command, CursorDraft, Mode, Options, Screen, Selection, Step, parse, resolve,
};
use serde::Deserialize;
use serde_json::{Value, json};

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Request {
    version: u8,
    id: u64,
    revision: u64,
    now_ms: u64,
    owner: String,
    options: String,
    appearance: String,
    text: String,
    intent: Command,
    screen: Screen,
    previous: Option<Selection>,
    typed_guide: bool,
    draft: Option<Lease>,
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Lease {
    selection: Selection,
    revision: u64,
    started_ms: u64,
}

/// Refer only to the caller's current, validated control array. A visual tip
/// always has index -1. The response contains no account, node ID or draft.
fn selection_ref(selection: &Selection, screen: &Screen, now: u64) -> Option<Value> {
    if !selection.current(now, screen) {
        return None;
    }
    let index = |target: &crate::Target| screen.targets.iter().position(|t| t == target);
    let (target, tip) = if selection.target.label == crate::Label::Pointer {
        (-1, Some(selection.target.bounds))
    } else {
        (index(&selection.target)? as i32, None)
    };
    let choices = selection
        .choices
        .iter()
        .map(index)
        .collect::<Option<Vec<_>>>()?;
    Some(json!({
        "target":target,"tip":tip,"choices":choices,"grid":selection.grid,
        "since_ms":selection.since_ms,"mark":selection.mark,"continuous":selection.continuous
    }))
}

fn propose(req: Request) -> Option<Value> {
    let screen = &req.screen;
    let options = Options::decode(&req.options);
    let prefs = Appearance::decode(&req.appearance);
    if req.version != 1
        || req.id == 0
        || req.owner != screen.owner
        || !screen.valid()
        || options.mode(screen.app) != screen.mode
        || prefs.encode() != req.appearance
        || !options.enabled()
    {
        return None;
    }
    let command = parse(&req.text, req.previous.is_some() || req.draft.is_some())?;
    if command != req.intent
        || matches!(
            command,
            Command::Blocked | Command::Unsupported | Command::Stop
        )
        || (req.typed_guide
            && !matches!(
                command,
                Command::Show | Command::Grid | Command::Point { .. }
            ))
    {
        return None;
    }
    let mut reply = json!({"version":1,"id":req.id,"revision":req.revision});
    if let Some(lease) = req.draft {
        if req.previous.is_some()
            || req.typed_guide
            || !matches!(
                command,
                Command::Edit { .. } | Command::Undo | Command::Redo
            )
            || screen.app != App::Goldy
            || screen.mode != Mode::Direct
            || !lease.selection.screen.same_window(screen)
        {
            return None;
        }
        let field = screen.unique(crate::Label::Search)?;
        if field.identity != lease.selection.target.identity || !screen.clear_target(field) {
            return None;
        }
        let draft = CursorDraft::new(lease.selection, lease.revision, lease.started_ms)?;
        if !draft.active(req.now_ms, req.revision) {
            return None;
        }
        // Kotlin owns the actual compare-and-set and undo stack. No existing
        // editor contents need to be copied across the native boundary.
        reply["kind"] = json!("draft");
        return Some(reply);
    }
    let step = resolve(&command, req.previous.as_ref(), screen, req.now_ms, &prefs);
    let (kind, message) = match &step {
        Step::Highlight { message, .. } => ("highlight", message.as_str()),
        Step::End { message } => ("end", message.as_str()),
        Step::Activate { .. } => ("activate", ""),
        Step::Change { .. } => ("change", ""),
    };
    if step.proposes_action()
        && (req.typed_guide
            || screen.mode != Mode::Direct
            || req
                .previous
                .as_ref()
                .is_some_and(|s| !s.current(req.now_ms, screen)))
    {
        return None;
    }
    reply["kind"] = json!(kind);
    reply["message"] = json!(message);
    if let Some(selection) = step.selection() {
        reply["selection"] = selection_ref(selection, screen, req.now_ms)?;
    }
    Some(reply)
}

/// Only for a trusted, local platform adapter after preflight. Never call from
/// a network endpoint. Malformed input and protocol drift fail closed.
pub fn resolve_mobile(raw: &str) -> String {
    if raw.len() <= 65_536
        && let Some(result) = serde_json::from_str(raw).ok().and_then(propose)
    {
        return result.to_string();
    }
    r#"{"kind":"denied"}"#.into()
}
