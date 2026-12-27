//! Typed, offline grading of goal-practice packets. No provider request or response can execute an
//! action, and a spoken attempt never appears in the feedback or the account snapshot.
use crate::{catalog, safety::safe_label};
use serde::{Deserialize, Serialize};
use std::collections::BTreeSet;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum Tool {
    Sequence,
    Match,
    Repair,
    Sort,
    Complete,
    Dialogue,
    Repeat,
    Privacy,
    Investigate,
    Compare,
}
pub const TOOLS: [Tool; 10] = [
    Tool::Sequence,
    Tool::Match,
    Tool::Repair,
    Tool::Sort,
    Tool::Complete,
    Tool::Dialogue,
    Tool::Repeat,
    Tool::Privacy,
    Tool::Investigate,
    Tool::Compare,
];

impl Tool {
    pub fn instruction(self) -> &'static str {
        match self {
            Self::Sequence => "Put the steps in order.",
            Self::Match => "Match each example to its purpose.",
            Self::Repair => "What could go wrong? Choose one correction.",
            Self::Sort => "Which facts can you check?",
            Self::Complete => "Recall the missing words.",
            Self::Dialogue => "Try a short conversation using fictional names.",
            Self::Repeat => "Read this aloud at a comfortable pace.",
            Self::Privacy => "Identify anything that should stay private.",
            Self::Investigate => "What would you check first?",
            Self::Compare => "Compare two attempts and name a change.",
        }
    }
    pub fn phrase(self) -> &'static str {
        match self {
            Self::Sequence => "practise the steps",
            Self::Match => "match examples",
            Self::Repair => "spot a mistake",
            Self::Sort => "separate facts from guesses",
            Self::Complete => "fill the gaps",
            Self::Dialogue => "rehearse a conversation",
            Self::Repeat => "practise speaking",
            Self::Privacy => "check for private details",
            Self::Investigate => "find the cause",
            Self::Compare => "spot the changes",
        }
    }
    pub fn from_phrase(phrase: &str) -> Option<Self> {
        let q = phrase.to_lowercase().replace("practice", "practise");
        TOOLS.into_iter().find(|tool| tool.phrase() == q)
    }
}

#[derive(Clone, Debug, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct Request {
    routine_id: usize,
    tool: Tool,
    locale: String,
}

impl Request {
    pub fn new(routine_id: usize, tool: Tool, locale: &str) -> Option<Self> {
        catalog::routines().get(routine_id)?;
        if !(2..=24).contains(&locale.len())
            || !locale
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'_' | b'-'))
        {
            return None;
        }
        let code = locale.split(['-', '_']).next()?.to_ascii_lowercase();
        let code = if code == "or" { "od" } else { &code };
        let tag = format!("{code}-IN");
        catalog::languages()
            .iter()
            .find(|l| l.category == "core" && l.id == tag)?;
        Some(Self {
            routine_id,
            tool,
            locale: tag,
        })
    }
    pub fn from_command(command: &str, locale: &str) -> Option<Self> {
        let (prefix, trigger) = command.split_once(" to ")?;
        Self::new(
            catalog::routine(trigger)?.id,
            Tool::from_phrase(prefix)?,
            locale,
        )
    }
}

#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields)]
pub struct Row {
    pub text: String,
    #[serde(default)]
    pub options: Vec<String>,
    #[serde(default)]
    pub detail: String,
    #[serde(default = "unset", skip_serializing)]
    answer: i8,
    #[serde(default, skip_serializing)]
    reason: String,
}

fn unset() -> i8 {
    -1
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct Packet {
    ok: bool,
    routine_id: usize,
    tool: Tool,
    locale: String,
    prompt: String,
    rows: Vec<Row>,
}

pub struct Exercise {
    pub prompt: String,
    rows: Vec<Row>,
    tool: Tool,
}

#[derive(Debug, Serialize, PartialEq, Eq)]
pub struct Feedback {
    pub matched: bool,
    pub message: &'static str,
    pub notes: Vec<String>,
}
fn safe(text: &str, limit: usize) -> bool {
    text.trim()==text && safe_label(text,limit) &&
        !pattern!(r"(?i)(?:\b(?:dose|insulin|medicine|medication|treatment|diagnosis|private key|my email|prescription|credit card|hey goldy|account number|ifsc|aadhaar|passport|phone number|my address|my name is|date of birth|dosage)\b|\p{Cf}|://|www\.|@|[{}<>])").is_match(text)
}
fn words(text: &str) -> Vec<String> {
    pattern!(r"[^\p{L}\p{M}\p{Nd}]+")
        .split(text)
        .filter(|s| !s.is_empty())
        .map(str::to_lowercase)
        .collect()
}
fn unique<'a>(items: impl Iterator<Item = &'a str>) -> bool {
    let mut seen = BTreeSet::new();
    items.into_iter().all(|v| seen.insert(v.to_lowercase()))
}
fn valid_rows(rows: &[Row], tool: Tool) -> bool {
    if !(1..=4).contains(&rows.len()) || !unique(rows.iter().map(|v| v.text.as_str())) {
        return false;
    }
    for (index, row) in rows.iter().enumerate() {
        let clue = tool == Tool::Investigate && index < 3;
        let valid_text = if tool == Tool::Complete {
            row.text.matches("___").count() == 1 && safe(&row.text.replace("___", "blank"), 160)
        } else {
            safe(&row.text, 160)
        };
        if !valid_text
            || row.options.len() > 3
            || !unique(row.options.iter().map(String::as_str))
            || row.options.iter().any(|v| !safe(v, 105))
        {
            return false;
        }
        if clue || tool == Tool::Compare {
            if !safe(&row.detail, 160) {
                return false;
            }
        } else if !row.detail.is_empty() {
            return false;
        }
        if (!clue || !row.reason.is_empty()) && !safe(&row.reason, 170) {
            return false;
        }
    }
    let choices = |n: usize, k: usize| {
        rows.len() == n
            && rows
                .iter()
                .all(|r| r.options.len() == k && (0..k as i8).contains(&r.answer))
    };
    let shared = |n| {
        choices(n, 3)
            && rows.iter().all(|r| r.options == rows[0].options)
            && rows.iter().map(|r| r.answer).collect::<BTreeSet<_>>().len() == n
    };
    match tool {
        Tool::Sequence => {
            if rows.len() != 3
                || rows.iter().all(|r| r.answer < 0)
                || rows
                    .iter()
                    .any(|r| !r.options.is_empty() || !(-1..=2).contains(&r.answer))
            {
                return false;
            }
            (0..3_i8).all(|mut current| {
                for _ in 0..3 {
                    if current >= 0 {
                        current = rows[current as usize].answer;
                    }
                }
                current == -1
            })
        }
        Tool::Match | Tool::Sort => shared(3),
        Tool::Repair => choices(2, 3),
        Tool::Complete => shared(2),
        Tool::Dialogue => choices(3, 2),
        Tool::Repeat => {
            rows.len() == 1
                && rows[0].answer == -1
                && rows[0].options.is_empty()
                && words(&rows[0].text).len() >= 2
        }
        Tool::Privacy | Tool::Compare => {
            rows.len() == 4
                && rows
                    .iter()
                    .all(|r| r.options.is_empty() && (0..=1).contains(&r.answer))
                && rows.iter().any(|r| r.answer == 0)
                && rows.iter().any(|r| r.answer == 1)
                && (tool != Tool::Compare
                    || rows
                        .iter()
                        .all(|r| (r.answer == 1) == (words(&r.text) != words(&r.detail))))
        }
        Tool::Investigate => {
            rows.len() == 4
                && rows[..3]
                    .iter()
                    .all(|r| r.answer == -1 && r.options.is_empty())
                && rows[3].options.len() == 3
                && (0..=2).contains(&rows[3].answer)
        }
    }
}

impl Exercise {
    pub fn parse(raw: &str, expected: &Request) -> Option<Self> {
        if !(16..=64000).contains(&raw.len()) || raw.chars().count() > 16000 {
            return None;
        }
        let packet: Packet = serde_json::from_str(raw).ok()?;
        if !packet.ok
            || packet.routine_id != expected.routine_id
            || packet.locale != expected.locale
            || packet.tool != expected.tool
            || !safe(&packet.prompt, 220)
            || !valid_rows(&packet.rows, packet.tool)
        {
            return None;
        }
        Some(Self {
            tool: packet.tool,
            prompt: packet.prompt,
            rows: packet.rows,
        })
    }

    pub fn visible_rows(&self, answers: &[usize]) -> Vec<&Row> {
        if !matches!(self.tool, Tool::Repair | Tool::Dialogue) {
            return self.rows.iter().collect();
        }
        let mut visible = vec![&self.rows[0]];
        if let Some(&index) = answers.first()
            && index < self.rows[0].options.len()
        {
            visible.push(
                &self.rows[if self.tool == Tool::Dialogue {
                    index + 1
                } else {
                    1
                }],
            );
        }
        visible
    }

    pub fn check(&self, answers: &[usize], transcript: &str) -> Option<Feedback> {
        let rows = &self.rows;
        if answers.len() > rows.len() {
            return None;
        }
        let distinct = answers.iter().collect::<BTreeSet<_>>().len() == answers.len();
        let selection = distinct && answers.iter().all(|&i| i < rows.len());
        let feedback = match self.tool {
            Tool::Sequence => {
                if !selection || answers.len() != rows.len() {
                    return None;
                }
                let mut notes = Vec::new();
                for (i, row) in rows.iter().enumerate() {
                    if row.answer >= 0
                        && answers.iter().position(|x| *x == row.answer as usize)?
                            > answers.iter().position(|x| *x == i)?
                    {
                        notes.push(row.reason.clone());
                    }
                }
                let matched = notes.is_empty();
                if matched {
                    notes = answers.iter().map(|&i| rows[i].reason.clone()).collect();
                }
                Feedback {
                    matched,
                    message: if matched {
                        "That order works."
                    } else {
                        "Check what needs to happen first."
                    },
                    notes,
                }
            }
            Tool::Privacy | Tool::Compare => {
                if answers.is_empty() || !selection {
                    return None;
                }
                let wrong: Vec<_> = rows
                    .iter()
                    .enumerate()
                    .filter(|(i, row)| answers.contains(i) != (row.answer == 1))
                    .collect();
                let matched = wrong.is_empty();
                let mut notes = Vec::new();
                if self.tool == Tool::Privacy {
                    notes.push(
                        rows.iter()
                            .map(|r| if r.answer == 1 { "•••" } else { &r.text })
                            .collect::<Vec<_>>()
                            .join(" "),
                    );
                }
                if matched {
                    notes.extend(
                        rows.iter()
                            .filter(|r| r.answer == 1)
                            .map(|r| r.reason.clone()),
                    );
                } else {
                    notes.extend(wrong.iter().map(|(_, row)| row.reason.clone()));
                }
                Feedback {
                    matched,
                    message: if self.tool == Tool::Privacy {
                        "Here’s a version with the private details hidden."
                    } else if matched {
                        "You spotted the changes."
                    } else {
                        "Take another look at these details."
                    },
                    notes,
                }
            }
            Tool::Investigate => {
                let &[a, b, choice] = answers else {
                    return None;
                };
                if a > 2 || b > 2 || a == b || choice > 2 {
                    return None;
                }
                let other = (0..3).find(|&i| i != a && i != b)?;
                let matched = choice == rows[3].answer as usize;
                Feedback {
                    matched,
                    message: if matched {
                        "The clues support that."
                    } else {
                        "One more clue may help."
                    },
                    notes: vec![rows[other].detail.clone(), rows[3].reason.clone()],
                }
            }
            Tool::Repeat => {
                if !answers.is_empty() || !safe(transcript.trim(), 180) {
                    return None;
                }
                let heard = words(transcript);
                if heard.is_empty() {
                    return None;
                }
                let target = words(&rows[0].text);
                let mut offset = 0;
                let mut missing = Vec::new();
                for token in &target {
                    if let Some(i) = heard[offset..].iter().position(|w| w == token) {
                        offset += i + 1;
                    } else {
                        missing.push(token.as_str());
                    }
                }
                let matched = target == heard;
                let mut notes = vec![rows[0].reason.clone()];
                if !missing.is_empty() {
                    notes.insert(0, missing.join(" · "));
                }
                Feedback {
                    matched,
                    message: if matched {
                        "The words match."
                    } else if missing.is_empty() {
                        "Try just the phrase as written."
                    } else {
                        "Listen again for these words."
                    },
                    notes,
                }
            }
            _ => {
                let visible = self.visible_rows(answers);
                if answers.len() != visible.len()
                    || (!distinct && matches!(self.tool, Tool::Match | Tool::Complete))
                {
                    return None;
                }
                let mut notes = Vec::new();
                let mut corrections = Vec::new();
                for (row, &choice) in visible.iter().zip(answers) {
                    if choice >= row.options.len() {
                        return None;
                    }
                    let expected = row.answer as usize;
                    let note = format!("{} — {}", row.options[expected], row.reason);
                    if expected != choice {
                        corrections.push(note.clone());
                    }
                    notes.push(note);
                }
                let matched = corrections.is_empty();
                Feedback {
                    matched,
                    message: if matched {
                        "That fits the situation."
                    } else {
                        "Consider this alternative."
                    },
                    notes: if matched { notes } else { corrections },
                }
            }
        };
        Some(feedback)
    }
}
