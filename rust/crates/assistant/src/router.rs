//! Resolve the complete command on an isolated transaction. Unknown, invalid and denied steps
//! discard all earlier changes and proposals, including a follow-up after a wake.
use crate::{
    Action, Kind, Reply, Safety, Session, State, actions, catalog,
    clock::{self, Clock},
    goals, life, math, plans, preflight, redact_otp, reply_language,
    safety::{digits, normalized},
    strip_wake,
};

pub(crate) struct Step {
    text: String,
    action: Option<Action>,
    ledger: bool,
}
impl Step {
    pub fn message(text: impl Into<String>) -> Self {
        Self {
            text: text.into(),
            action: None,
            ledger: false,
        }
    }
    pub fn proposal(text: impl Into<String>, action: Action) -> Self {
        Self {
            text: text.into(),
            action: Some(action),
            ledger: false,
        }
    }
}

fn polite(text: &str) -> &str {
    let start = pattern!(
        r"(?i)^(?:(?:can|could|would|will) you )?(?:please |kindly |just |कृपया |ज़रा |जरा |zara |দয়া করে )?"
    );
    let q = start.find(text).map_or(text, |m| &text[m.end()..]);
    if literal(q) {
        return q;
    }
    pattern!(r"(?i) (?:for me|please|for me please)$")
        .find(q)
        .map_or(q, |m| &q[..m.start()])
}

fn literal(text: &str) -> bool {
    pattern!(r"(?i)^(?:type|write|dictate|enter text|add text|likho|take a note|make a note|note|add task|add a task|काम जोड़ो|কাজ যোগ করো|save greeting|save post|draft(?: a)? (?:message|post|greeting)) ").is_match(text)
}
fn parts(text: &str) -> Vec<&str> {
    let mut items = Vec::new();
    let mut start = 0;
    for m in pattern!(r"(?i)\s+(?:and(?:\s+then)?|और फिर|তারপর|ফির)\s+|,\s*").find_iter(text)
    {
        if m.as_str() == ","
            && text[..m.start()].ends_with(char::is_numeric)
            && text[m.end()..].starts_with(char::is_numeric)
        {
            continue;
        }
        items.push(text[start..m.start()].trim());
        start = m.end();
        if items.len() >= 5 {
            break;
        }
    }
    items.push(text[start..].trim());
    items
}

fn allowed_macro(action: &Action) -> bool {
    match action {
        Action::Navigate { .. } | Action::Timer { .. } => true,
        Action::Device { operation } => matches!(
            operation.as_str(),
            "ring_mode" | "vibrate_mode" | "media_pause" | "media_play" | "dnd_settings"
        ),
        _ => false,
    }
}

fn step(
    state: &mut State,
    session: &Session,
    now: &Clock,
    raw: &str,
    language: &str,
    single: bool,
) -> Result<Option<Step>, &'static str> {
    let cleaned = normalized(raw);
    let q = catalog::canonical(&cleaned);
    if let Some(plan) = plans::parse(q) {
        return Ok(Some(Step::message(plan.answer())));
    }
    if pattern!(r"^(?:dictate \S+ words at |schedule \S+ posts at )").is_match(q) {
        return Err("Use positive whole numbers for this estimate.");
    }
    if q == "gst" || q == "जीएसटी" {
        return Err("Add GST or find the tax already included?");
    }
    if let Some(answer) = math::evaluate(q) {
        // Keep a numerical result distinguishable from a standalone private verification code.
        let answer = if answer.contains('=') && !answer.chars().any(char::is_alphabetic) {
            format!("Result {answer}")
        } else {
            answer
        };
        return Ok(Some(Step::message(answer)));
    }
    if let Some(step) = actions::settings(&mut state.settings, q)? {
        return Ok(Some(step));
    }
    if let Some(step) = actions::navigation(q) {
        return Ok(Some(step));
    }
    if let Some(step) = actions::devices(q) {
        return Ok(Some(step));
    }
    if let Some(step) = actions::clock_intent(&digits(q))? {
        return Ok(Some(step));
    }
    if let Some(message) = life::execute(&mut state.life, raw, q, now, language)? {
        return Ok(Some(Step {
            ledger: true,
            ..Step::message(message)
        }));
    }
    if !single {
        return Ok(None);
    }
    if let Some(step) = state.life.check_ins.handle(raw, now)? {
        return Ok(Some(step));
    }
    if let Some(step) = crate::coach::resolve(&mut state.life, q, now)? {
        return Ok(Some(step));
    }
    if let Some(step) = goals::execute(&mut state.life, q, now)? {
        return Ok(Some(step));
    }
    if let Some(step) = actions::reminder(raw, now, session)? {
        return Ok(Some(step));
    }
    actions::single(raw, q)
}

pub fn handle(state: &mut State, session: &Session, text: &str) -> Reply {
    let base = |kind: Kind, text: &str| Reply {
        kind,
        text: text.into(),
        language: "en-IN".into(),
        actions: vec![],
    };
    if state.account != session.account || state.account.trim().is_empty() {
        return base(Kind::Blocked, "Your account changed. Please sign in again.");
    }
    let stop = |s: &mut State| {
        s.settings.listening = false;
        base(Kind::Stopped, "Listening and replies paused.")
    };
    let blocked = || {
        base(
            Kind::Blocked,
            "Please handle payments, private codes and confirmations yourself.",
        )
    };
    match preflight(text) {
        Safety::Stop => return stop(state),
        Safety::Block => return blocked(),
        Safety::Allow => {}
    }
    if text.contains('\n') {
        return blocked();
    }
    if !state.valid() {
        return base(
            Kind::Blocked,
            "Check the saved account data before continuing.",
        );
    }
    let Some(now) = Clock::new(session) else {
        return base(Kind::Clarify, "Check your device clock.");
    };
    let original = strip_wake(text).trim();
    let raw = if literal(polite(original)) {
        polite(original)
    } else {
        polite(original.trim_end_matches(['.', '!', '?', '।', '॥', '؟', '،', '۔', '…', ' ']))
    };
    let language = reply_language(raw, &state.settings.language);
    let say = |kind, text: String| Reply {
        kind,
        text,
        language: language.clone(),
        actions: vec![],
    };
    if raw.is_empty() {
        return say(Kind::Clarify, "What would you like to do?".into());
    }
    if let Some(answer) = clock::answer(raw, session, &state.settings.language) {
        return say(Kind::Answer, answer);
    }
    let q = normalized(raw);
    if let Some(selection) =
        pattern!(r"^(?:translate|say|how do i say) (.+) (?:in|into|to) (\S+)$").captures(&q)
        && let Some(locale) = crate::language::locale_name(&selection[2])
        && let Some(phrase) = catalog::travel_phrase(&selection[1], locale)
    {
        return Reply {
            kind: Kind::Answer,
            text: phrase.into(),
            language: locale.into(),
            actions: vec![],
        };
    }
    if let Some(answer) = math::prices(&q) {
        return say(Kind::Answer, answer);
    }
    // Only complete recognized compound requests can reserve conjunctions. Literal drafts are inert.
    let one = literal(raw)
        || matches!(
            q.as_str(),
            "open date and time settings" | "open date and time"
        )
        || pattern!(r"^(?:urgent|later) and (?:low|high) impact$").is_match(&q)
        || q.starts_with("help me draft and review ")
        || q.starts_with("open youtube and ")
        || catalog::study_command(&q).is_some()
        || goals::Scenario::parse(raw).is_some();
    let elements = if one { vec![raw] } else { parts(raw) };
    let single = elements.len() == 1;
    let divide = || {
        say(
            Kind::Clarify,
            "Nothing changed. Try these commands one at a time.".into(),
        )
    };
    if elements.len() > 5 || elements.iter().any(|s| s.is_empty()) {
        return divide();
    }
    for item in &elements {
        match preflight(polite(item)) {
            Safety::Stop => return stop(state),
            Safety::Block => return blocked(),
            Safety::Allow => {}
        }
    }
    let mut working = state.clone();
    working.life.refresh(&now);
    let before = working.clone();
    let mut actions = Vec::new();
    let mut messages = Vec::new();
    let mut ledger = false;
    for item in elements {
        match step(&mut working, session, &now, polite(item), &language, single) {
            Ok(Some(step)) => {
                if let Some(action) = step.action {
                    if !single && !allowed_macro(&action) {
                        return divide();
                    }
                    actions.push(action);
                }
                ledger |= step.ledger;
                messages.push(step.text);
            }
            Ok(None) if single => return say(Kind::Unhandled, "I can’t do that offline.".into()),
            Ok(None) => return divide(),
            Err(reason) => return say(Kind::Clarify, reason.into()),
        }
    }
    let updated = working != before;
    if !single
        && updated
        && actions
            .iter()
            .any(|a| !matches!(a, Action::Navigate { .. }))
    {
        return divide();
    }
    if !working.valid() {
        return divide();
    }
    if updated || ledger {
        *state = working;
    }
    let kind = if !actions.is_empty() {
        Kind::Intent
    } else if updated {
        Kind::Updated
    } else {
        Kind::Answer
    };
    Reply {
        kind,
        text: redact_otp(&messages.join(" ")),
        language,
        actions,
    }
}
