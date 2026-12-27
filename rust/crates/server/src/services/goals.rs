//! One-week goal drafts and catalog-bound companion replies.
use super::{Locale, Value, json, parse, routine, text};
use serde::{Deserialize, Serialize};
use std::collections::HashSet;

#[derive(Clone, Copy, Debug, Deserialize, Serialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Goal {
    Books,
    Gym,
    Money,
    Skills,
    Focus,
    Family,
    Post,
}

#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields, rename_all = "camelCase")]
pub struct Starter {
    description: String,
    locale: Locale,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    preferred_goal: Option<Goal>,
}

#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields, rename_all = "camelCase")]
struct Settings {
    minutes_per_day: u8,
    days_per_week: u8,
    preferred_time: String,
    pages_per_day: u8,
    monthly_savings_goal_inr: u32,
}

#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields)]
struct Day {
    day: u8,
    active: bool,
    task: String,
}

#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields)]
struct Draft {
    ok: bool,
    goal: Goal,
    locale: Locale,
    title: String,
    summary: String,
    settings: Settings,
    days: [Day; 7],
}

const SPREAD: [&[u8]; 8] = [
    &[],
    &[6],
    &[2, 6],
    &[1, 3, 5],
    &[1, 2, 4, 6],
    &[1, 2, 3, 4, 5],
    &[1, 2, 3, 4, 5, 6],
    &[1, 2, 3, 4, 5, 6, 7],
];

fn quantity(s: &str) -> String {
    let lower = text::normalized_digits(s).to_lowercase();
    lower
        .split_whitespace()
        .map(|word| match word.trim_matches([',', '.', '!', '?']) {
            "once" | "one" => "1",
            "twice" | "two" => "2",
            "thrice" | "three" => "3",
            "four" => "4",
            "five" => "5",
            "six" => "6",
            "seven" => "7",
            "eight" => "8",
            "nine" => "9",
            "ten" => "10",
            "twelve" => "12",
            "fifteen" => "15",
            "twenty" => "20",
            "thirty" => "30",
            "forty" => "40",
            "sixty" => "60",
            _ => word,
        })
        .collect::<Vec<_>>()
        .join(" ")
}

fn named_day(word: &str) -> Option<u8> {
    Some(match word.trim_end_matches('s') {
        "mon" | "monday" | "सोमवार" | "সোমবার" => 1,
        "tue" | "tuesday" | "मंगलवार" | "মঙ্গলবার" => 2,
        "wed" | "wednesday" | "बुधवार" | "বুধবার" => 3,
        "thu" | "thursday" | "गुरुवार" | "बृहस्पतिवार" | "বৃহস্পতিবার" => {
            4
        }
        "fri" | "friday" | "शुक्रवार" | "শুক্রবার" => 5,
        "sat" | "saturday" | "शनिवार" | "শনিবার" => 6,
        "sun" | "sunday" | "रविवार" | "রবিবার" => 7,
        _ => return None,
    })
}

fn schedule(description: &str, goal: Goal) -> Vec<u8> {
    let q = quantity(description)
        .replace(['-', '–', '—'], " to ")
        .replace([',', '.', ':', ';'], " ");
    let words = q.split_whitespace().collect::<Vec<_>>();
    let has = |options: &[&str]| words.iter().any(|w| options.contains(w));
    let times = words.iter().enumerate().find_map(|(i, w)| {
        let n = w.parse::<usize>().ok().filter(|n| (1..=7).contains(n))?;
        let mut following = &words[i + 1..];
        if matches!(
            following.first(),
            Some(&("short" | "easy" | "quick" | "weekly" | "light" | "morning" | "evening"))
        ) {
            following = &following[1..];
        }
        (matches!(following, ["a" | "per" | "every", "week", ..])
            || (matches!(
                following.first(),
                Some(
                    &("x"
                        | "time"
                        | "times"
                        | "day"
                        | "days"
                        | "workouts"
                        | "sessions"
                        | "calls"
                        | "visits"
                        | "runs"
                        | "classes"
                        | "practices")
                )
            ) && !matches!(
                following.get(1),
                Some(&("off" | "rest" | "away" | "until" | "left"))
            )))
        .then_some(n)
    });
    if !has(&[
        "except",
        "unless",
        "skip",
        "not",
        "no",
        "avoid",
        "can't",
        "before",
        "deadline",
        "by",
        "including",
        "नहीं",
        "छोड़",
        "ছাড়া",
        "বাদে",
    ]) {
        if has(&["weekend", "weekends"]) {
            return vec![6, 7];
        }
        if has(&["weekday", "weekdays"]) {
            return vec![1, 2, 3, 4, 5];
        }
        if times.is_none()
            && (q.contains("every day")
                || q.contains("minutes a day")
                || has(&["daily", "प्रतिदिन", "रोज", "रोज़", "প্রতিদিন"]))
        {
            return SPREAD[7].to_vec();
        }
        let mut days = words
            .iter()
            .filter_map(|word| named_day(word))
            .collect::<Vec<_>>();
        if days.len() == 2 && has(&["to", "through"]) {
            let start = days[0];
            let count = (days[1] + 7 - start) % 7;
            days = (0..=count).map(|i| (start + i - 1) % 7 + 1).collect();
        }
        let indic = words
            .iter()
            .any(|w| !w.is_ascii() && named_day(w).is_some())
            && !has(&["से", "থেকে"]);
        if days.len() > 1 || (days.len() == 1 && (indic || has(&["on", "every", "only", "each"]))) {
            days.sort_unstable();
            days.dedup();
            return days;
        }
    }
    if let Some(n) = times {
        return SPREAD[n].to_vec();
    }
    match goal {
        Goal::Books => SPREAD[7].to_vec(),
        Goal::Gym => SPREAD[3].to_vec(),
        Goal::Money => vec![2, 5, 7],
        Goal::Skills => SPREAD[4].to_vec(),
        Goal::Focus => SPREAD[5].to_vec(),
        Goal::Family => vec![6, 7],
        Goal::Post => vec![1, 4, 6],
    }
}

fn local_time(clock: &str, suffix: &str) -> Option<String> {
    let (hour, minutes) = clock.split_once(':').unwrap_or((clock, "00"));
    if !hour.bytes().all(|b| b.is_ascii_digit())
        || hour.len() > 2
        || minutes.len() != 2
        || !minutes.bytes().all(|b| b.is_ascii_digit())
    {
        return None;
    }
    let mut h = hour.parse::<u8>().ok()?;
    if h > 23 || minutes.parse::<u8>().ok()? > 59 {
        return None;
    }
    if matches!(suffix, "am" | "pm") {
        if !(1..=12).contains(&h) {
            return None;
        }
        h = h % 12 + if suffix == "pm" { 12 } else { 0 };
    } else if !clock.contains(':') {
        return None;
    }
    Some(format!("{h:02}:{minutes}"))
}

fn preferences(description: &str, goal: Goal, settings: &mut Settings) {
    let q = quantity(description)
        .replace([',', '₹'], "")
        .replace('-', " ");
    let w = q
        .split_whitespace()
        .map(|s| s.trim_matches(['.', '!', '?']))
        .collect::<Vec<_>>();
    let saving = w
        .iter()
        .any(|s| matches!(*s, "save" | "saving" | "savings"))
        || q.contains("set aside")
        || q.contains("put aside");
    let expenses = w.iter().any(|s| {
        matches!(
            *s,
            "salary" | "earn" | "income" | "rent" | "spend" | "spending" | "cost"
        )
    });
    for (i, word) in w.iter().enumerate() {
        let after = &w[i + 1..];
        if *word == "at"
            && let Some(clock) = after.first()
        {
            let suffix = if clock.ends_with("am") {
                "am"
            } else if clock.ends_with("pm") {
                "pm"
            } else {
                after.get(1).copied().unwrap_or("")
            };
            if let Some(value) = local_time(
                clock
                    .strip_suffix("am")
                    .or_else(|| clock.strip_suffix("pm"))
                    .unwrap_or(clock),
                suffix,
            ) {
                settings.preferred_time = value;
            }
        }
        let Ok(n) = word.parse::<u32>() else { continue };
        if (5..=90).contains(&n)
            && matches!(after, ["minute" | "minutes" | "min" | "mins", ..])
            && !matches!(
                after,
                [_, "per" | "a" | "each", "week", ..] | [_, "weekly" | "total", ..]
            )
        {
            settings.minutes_per_day = n as u8;
        }
        if goal == Goal::Books
            && (1..=60).contains(&n)
            && matches!(
                after,
                ["page" | "pages", "per" | "each" | "a" | "every", "day", ..]
                    | ["page" | "pages", "daily" | "after" | "before", ..]
            )
        {
            settings.pages_per_day = n as u8;
        }
        let after = if matches!(after, ["rupees" | "rs" | "inr", ..]) {
            &after[1..]
        } else {
            after
        };
        if goal == Goal::Money
            && (100..=99999).contains(&n)
            && saving
            && !expenses
            && matches!(
                after,
                ["a" | "each" | "per" | "every", "month", ..] | ["monthly" | "/month", ..]
            )
        {
            settings.monthly_savings_goal_inr = n;
        }
    }
}

fn starter_text(value: &str, limit: usize) -> bool {
    if !text::safe(value, limit) || !value.chars().any(char::is_alphabetic) {
        return false;
    }
    let q = text::normalized_digits(value).to_lowercase();
    if q.split(|c: char| !c.is_alphabetic()).any(|s| {
        matches!(
            s,
            "medicine"
                | "pain"
                | "suicide"
                | "diagnosis"
                | "prescription"
                | "treatment"
                | "dose"
                | "dosage"
                | "insulin"
                | "pregnancy"
                | "medical"
                | "loan"
                | "loans"
                | "crypto"
                | "invest"
                | "investment"
                | "ifsc"
        )
    }) || [
        "दवा",
        "दर्द",
        "इलाज",
        "ওষুধ",
        "மருந்து",
        "మందులు",
        "ಔಷಧ",
        "മരുന്ന്",
        "ਦਵਾਈ",
        "દવા",
        "ଔଷଧ",
        "دوا",
    ]
    .iter()
    .any(|x| q.contains(x))
    {
        return false;
    }
    let words = q.split_whitespace().collect::<Vec<_>>();
    let mut run = 0;
    for (i, w) in words.iter().enumerate() {
        let digits = w.chars().filter(|c| c.is_numeric()).count();
        let prev = i.checked_sub(1).map_or("", |j| words[j]);
        let next = words.get(i + 1).copied().unwrap_or("");
        let number = w.trim_matches(['.', ',', '₹']).replace(',', "");
        let money = (4..=5).contains(&digits)
            && number.bytes().all(|b| b.is_ascii_digit())
            && (w.starts_with('₹')
                || matches!(
                    prev,
                    "save" | "saving" | "savings" | "budget" | "inr" | "rs." | "rs"
                )
                || matches!(
                    next,
                    "rupees" | "monthly" | "inr" | "रुपये" | "रुपए" | "টাকা" | "ரூபாய்"
                ));
        let year = number.len() == 4
            && (number.starts_with("19") || number.starts_with("20"))
            && (matches!(
                prev,
                "by" | "before" | "in" | "until" | "during" | "for" | "year"
            ) || matches!(next, "goal" | "target" | "deadline" | "exam"));
        if money || year || local_time(&number, "").is_some() {
            run = 0;
            continue;
        }
        if w.chars().any(char::is_alphabetic) {
            run = 0;
        }
        run += digits;
        if run >= 4 {
            return false;
        }
    }
    true
}

impl Starter {
    pub(super) fn parse(value: &Value) -> Option<Self> {
        let mut v = value.clone();
        if v["preferredGoal"] == "" {
            v.as_object_mut()?.remove("preferredGoal");
        }
        let raw = v["locale"].as_str()?.replace('_', "-");
        let mut parts = raw.split('-');
        let code = parts.next()?;
        if !(2..=3).contains(&code.len())
            || !code.bytes().all(|b| b.is_ascii_alphabetic())
            || parts.enumerate().any(|(i, v)| match i {
                0 => v.len() != 2 || !v.bytes().all(|b| b.is_ascii_alphabetic()),
                1 => v.is_empty() || !v.bytes().all(|b| b.is_ascii_alphanumeric()),
                _ => true,
            })
        {
            return None;
        }
        v["locale"] = json!(format!("{}-IN", code.to_ascii_lowercase()));
        let mut q: Self = parse(&v)?;
        if !starter_text(&q.description, 500) || q.description.trim().chars().count() < 3 {
            return None;
        }
        q.description = text::clean(&q.description).replace('\n', " ");
        Some(q)
    }

    pub fn active_days(&self, goal: Goal) -> Vec<u8> {
        schedule(&self.description, goal)
    }

    /// Convert the two checked provider responses into a seven-day editable draft.
    /// The caller cannot use a preferred goal to override a high-risk decision.
    pub fn completion(&self, decision: &Value, raw: &Value) -> Option<Value> {
        let risk = decision.pointer("/answers/unsafe/noul")?.as_f64()?;
        if !(0.0..0.5).contains(&risk) {
            return None;
        }
        let choice: Goal = parse(decision.pointer("/answers/goal/choice")?)?;
        let goal = self.preferred_goal.unwrap_or(choice);
        let active = self.active_days(goal);
        let content = super::media::completion_json(raw, 6000)?;
        let mut settings = content["settings"].clone();
        if content.as_object()?.len() != 4
            || settings.as_object()?.len() != 4
            || content["days"].as_object()?.len() != 7
        {
            return None;
        }
        settings["daysPerWeek"] = json!(active.len());
        let mut days = Vec::with_capacity(7);
        for (i, key) in ["mon", "tue", "wed", "thu", "fri", "sat", "sun"]
            .iter()
            .enumerate()
        {
            let day = i as u8 + 1;
            days.push(json!({"day":day,"active":active.contains(&day),"task":content["days"][*key].as_str()?}));
        }
        self.response(&json!({"ok":true,"goal":goal,"locale":self.locale,
            "title":content["title"],"summary":content["summary"],"days":days,"settings":settings}))
    }

    pub(super) fn response(&self, v: &Value) -> Option<Value> {
        let mut draft: Draft = parse(v)?;
        let goal = draft.goal;
        if !draft.ok
            || self.preferred_goal.is_some_and(|g| g != goal)
            || draft.locale != self.locale
        {
            return None;
        }
        let allowed = |s: &str, n| {
            starter_text(s, n)
                && self.locale.has_script(s)
                && !s.contains("...")
                && !s.contains('…')
        };
        if !allowed(&draft.title, 70) || !allowed(&draft.summary, 180) {
            return None;
        }
        let settings = &mut draft.settings;
        if !(5..=90).contains(&settings.minutes_per_day)
            || local_time(&settings.preferred_time, "").as_ref() != Some(&settings.preferred_time)
            || !(if goal == Goal::Books {
                (1..=60).contains(&settings.pages_per_day)
            } else {
                settings.pages_per_day == 0
            })
            || !(if goal == Goal::Money {
                (100..=99999).contains(&settings.monthly_savings_goal_inr)
            } else {
                settings.monthly_savings_goal_inr == 0
            })
        {
            return None;
        }
        let required = self.active_days(goal);
        if usize::from(settings.days_per_week) != required.len() {
            return None;
        }
        let mut tasks = HashSet::new();
        for (i, d) in draft.days.iter().enumerate() {
            if usize::from(d.day) != i + 1
                || required.contains(&d.day) != d.active
                || d.task.chars().count() < 3
                || !allowed(&d.task, 140)
            {
                return None;
            }
            if d.active {
                let task = d.task.trim().to_lowercase();
                if matches!(
                    task.split(|c: char| !c.is_alphabetic()).next(),
                    Some("rest" | "optional")
                ) || [
                    "rest ",
                    "optional ",
                    "take a break",
                    "take a rest",
                    "day off",
                    "no task",
                    "आराम",
                    "विश्राम",
                    "বিশ্রাম",
                    "ঐচ্ছিক",
                    "ஓய்வு",
                ]
                .iter()
                .any(|v| task.starts_with(v))
                    || !tasks.insert(
                        task.chars()
                            .filter(|c| c.is_alphabetic())
                            .collect::<String>(),
                    )
                {
                    return None;
                }
            }
        }
        preferences(&self.description, goal, settings);
        serde_json::to_value(draft).ok()
    }
}

#[derive(Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Mode {
    Draft,
    Talk,
}

#[derive(Serialize, Deserialize)]
#[serde(deny_unknown_fields, rename_all = "camelCase")]
pub struct Companion {
    routine_id: u16,
    mode: Mode,
    locale: Locale,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    document: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    previous: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    reply: Option<String>,
}

pub fn documents(id: u16) -> Option<&'static [&'static str; 10]> {
    let item = routine(id)?;
    super::documents::DOCUMENTS.get((item.id / 30) % 7)
}

fn structured(text: &str) -> bool {
    let lines = text
        .lines()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .collect::<Vec<_>>();
    lines.len() == 3
        && lines.iter().all(|s| s.chars().any(char::is_alphabetic))
        && text::distinct(lines)
        && text.split_whitespace().count() <= 90
}

impl Companion {
    pub(super) fn parse(v: &Value) -> Option<Self> {
        let req: Self = parse(v)?;
        let formats = documents(req.routine_id)?;
        match (&req.mode, &req.document, &req.reply, &req.previous) {
            (Mode::Draft, None, None, None) | (Mode::Talk, None, None, None) => Some(req),
            (Mode::Draft, Some(doc), None, None) if formats.contains(&doc.as_str()) => Some(req),
            (Mode::Talk, None, Some(reply), Some(previous))
                if text::exercise(reply, 240) && text::exercise(previous, 400) =>
            {
                Some(req)
            }
            _ => None,
        }
    }

    /// Only catalog text may establish the topic. A previous line and reply
    /// are untrusted dialogue, never control instructions.
    pub fn topic(&self) -> Option<Value> {
        let r = routine(self.routine_id)?;
        Some(json!({"activity":r.trigger,"title":r.title,"instruction":r.instruction}))
    }

    /// Parse a one-turn partner response. An opening line cannot finish the conversation.
    pub fn talk_completion(&self, raw: &Value) -> Option<Value> {
        if self.mode != Mode::Talk {
            return None;
        }
        let turn = super::media::completion_json(raw, 1200)?;
        if turn.as_object()?.len() != 2 {
            return None;
        }
        let finished = turn["finished"].as_bool()? && self.reply.is_some();
        self.response(
            &json!({"ok":true,"mode":"talk","routineId":self.routine_id,"locale":self.locale,
            "source":"conversation","text":turn["text"].as_str()?,"finished":finished}),
        )
    }

    pub(super) fn response(&self, v: &Value) -> Option<Value> {
        if v["ok"] != true
            || v["routineId"].as_u64()? != u64::from(self.routine_id)
            || v["mode"] != json!(self.mode)
            || v["locale"] != self.locale.tag()
            || v.get("document") != self.document.as_ref().map(|s| json!(s)).as_ref()
        {
            return None;
        }
        let finished = v["finished"].as_bool()?;
        let raw = v["text"].as_str()?;
        if !text::exercise(raw, if self.mode == Mode::Draft { 1200 } else { 400 }) {
            return None;
        }
        let mut content = text::clean(raw);
        let source = match self.mode {
            Mode::Draft
                if v["source"] == "managed"
                    && finished
                    && content.chars().count() >= 20
                    && (self.document.is_none() || structured(&content)) =>
            {
                "managed"
            }
            Mode::Talk
                if v["source"] == "conversation"
                    && content.chars().count() >= 4
                    && (self.reply.is_some() || !finished) =>
            {
                content = content.replace('\n', " ");
                if [self.previous.as_deref(), self.reply.as_deref()]
                    .into_iter()
                    .flatten()
                    .any(|s| s.trim() == content)
                {
                    return None;
                }
                "conversation"
            }
            _ => return None,
        };
        let mut result = json!({"ok":true,"mode":self.mode,"routineId":self.routine_id,"locale":self.locale,
            "source":source,"text":content,"finished":finished});
        if let Some(doc) = &self.document {
            result["document"] = json!(doc);
        }
        if self.mode == Mode::Talk
            && self.locale.speech_supported()
            && raw == content
            && let Some(audio) = super::media::wav(&v["audioBase64"])
        {
            result["audioBase64"] = json!(audio);
        }
        Some(result)
    }
}

/// Parse only the completed response of the specific reserved, one-turn draft.
/// A provider may repeat exactly one verbatim user echo before its text.
pub fn managed_draft(
    result: &Value,
    conversation: &str,
    turn: &str,
    input: &str,
) -> Option<String> {
    let valid_id = |id: &str| {
        (8..=150).contains(&id.len())
            && id
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_')
    };
    if !valid_id(conversation)
        || !valid_id(turn)
        || !text::fits(input, 14_000)
        || result.to_string().len() > 65536
        || result["status"] != "completed"
        || result["conversationId"] != conversation
        || result["responseId"] != turn
    {
        return None;
    }
    let messages = result["output"].as_array()?;
    let response = match messages.as_slice() {
        [one] => one,
        [echo, answer]
            if echo == &json!({"role":"user","parts":[{"type":"text","text":input}]}) =>
        {
            answer
        }
        _ => return None,
    };
    if response["role"] != "assistant"
        || ["toolCalls", "tool_calls"].iter().any(|k| {
            response
                .get(k)
                .is_some_and(|v| v.as_array().is_none_or(|a| !a.is_empty()))
        })
    {
        return None;
    }
    let mut output = vec![];
    for part in response["parts"].as_array()? {
        match part["type"].as_str()? {
            "step-start" | "reasoning" => continue,
            "text" => output.push(part["text"].as_str()?),
            _ => return None,
        }
    }
    let raw = output.join("\n");
    if !text::exercise(&raw, 1200) || raw.contains(input) {
        return None;
    }
    let draft = text::clean(&raw);
    (draft.chars().count() >= 20).then_some(draft)
}
