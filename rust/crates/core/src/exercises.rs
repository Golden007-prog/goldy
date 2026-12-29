//! Local cursor exercises. Only reviewed catalog entries become drafts.
//! No platform adapter, permissions, account data, transcript storage or network.
use crate::{
    assistant::catalog,
    cursor::{self, Command, Direction, Label},
    policy,
};
use serde::Serialize;
use std::sync::LazyLock;

pub const GROUPS: [&str; 14] = [
    "Maths",
    "Science",
    "Society",
    "Words",
    "Technology",
    "Arts",
    "Life skills",
    "Read More Books",
    "Hit the Gym",
    "Save More Money",
    "Learn a New Skill",
    "Stop Procrastinating",
    "Call Family More",
    "Post More Online",
];
const TRACKS: [&str; 7] = [
    "maths", "science", "society", "words", "tech", "arts", "life",
];
const fn pairs(n: usize) -> usize {
    n * (n - 1) / 2
}
pub const TOTAL: usize = 7 * pairs(120) + 7 * pairs(60);
const STUDY: [&str; 7] = [
    "Two flashcards",
    "Quick quiz",
    "Study outline",
    "Peer lesson",
    "Revision checklist",
    "Worked examples",
    "One-minute talk",
];
const HABITS: [&str; 7] = [
    "First and next",
    "Two-day plan",
    "Backup plan",
    "Time budget",
    "Progress review",
    "Weekly checklist",
    "Tiny start",
];

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct Card {
    pub id: usize,
    pub group: usize,
    pub title: String,
    pub kind: String,
    pub left: String,
    pub right: String,
}
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Default)]
pub struct Page {
    pub total: usize,
    pub items: Vec<Card>,
}
#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct Frame {
    pub card: Card,
    pub left_detail: String,
    pub right_detail: String,
    pub target: Option<usize>,
    pub choosing: bool,
    pub opened: Option<usize>,
    pub output: String,
    pub feedback: String,
    pub next: String,
    pub paused: bool,
    pub stopped: bool,
    pub effects: u32,
}

struct Item {
    name: &'static str,
    detail: &'static str,
    search: String,
}
static DATA: LazyLock<[Vec<Item>; 14]> = LazyLock::new(|| {
    let mut groups: [Vec<Item>; 14] = std::array::from_fn(|_| Vec::new());
    for t in catalog::topics() {
        let g = TRACKS
            .iter()
            .position(|&s| s == t.group)
            .expect("Known study track");
        groups[g].push(Item {
            name: t.name,
            detail: t.question,
            search: format!("{} {} {}", GROUPS[g], t.subject, t.name).to_lowercase(),
        });
    }
    // A topic and a routine can share a heading (e.g. Model evaluation).
    // Prefer the actionable routine trigger in this case so search results are distinct.
    let study_names: std::collections::HashSet<_> =
        catalog::topics().iter().map(|t| t.name).collect();
    for r in catalog::routines() {
        let g = GROUPS
            .iter()
            .position(|&s| s == r.goal)
            .expect("Known goal");
        groups[g].push(Item {
            name: if study_names.contains(r.title) {
                r.trigger
            } else {
                r.title
            },
            detail: r.instruction,
            search: format!("{} {} {}", r.goal, r.title, r.trigger).to_lowercase(),
        });
    }
    groups
});

#[derive(Debug, Clone, Copy)]
struct Pair {
    id: usize,
    group: usize,
    a: usize,
    b: usize,
}
impl Pair {
    fn get(id: usize) -> Option<Self> {
        if !(1..=TOTAL).contains(&id) {
            return None;
        }
        let mut n = id - 1;
        for (group, items) in DATA.iter().enumerate() {
            let size = pairs(items.len());
            if n >= size {
                n -= size;
                continue;
            }
            // Triangular order yields each unordered pair once, with no self-pairs.
            for a in 0..items.len() - 1 {
                let following = items.len() - a - 1;
                if n < following {
                    return Some(Self {
                        id,
                        group,
                        a,
                        b: a + 1 + n,
                    });
                }
                n -= following;
            }
        }
        None
    }
    fn sides(self) -> [&'static Item; 2] {
        [&DATA[self.group][self.a], &DATA[self.group][self.b]]
    }
    fn kind(self) -> &'static str {
        let formats = if self.group < 7 { STUDY } else { HABITS };
        formats[(self.id - 1) % formats.len()]
    }
    fn card(self) -> Card {
        let [left, right] = self.sides();
        Card {
            id: self.id,
            group: self.group,
            title: format!("{} + {}", left.name, right.name),
            kind: self.kind().into(),
            left: left.name.into(),
            right: right.name.into(),
        }
    }
}

/// Retain 1,260 labels, filter at most 120 at a time, and construct only requested cards.
pub fn browse(query: &str, group: Option<usize>, offset: usize, limit: usize) -> Page {
    let mut page = Page::default();
    if group.is_some_and(|g| g >= GROUPS.len())
        || query.chars().count() > 80
        || query.chars().any(char::is_control)
    {
        return page;
    }
    let query = query.trim().to_lowercase();
    let limit = limit.min(12);
    if let Some(number) = query.strip_prefix('#') {
        if let Ok(id) = number.parse::<usize>()
            && let Some(pair) = Pair::get(id)
            && group.is_none_or(|g| g == pair.group)
        {
            page.total = 1;
            if offset == 0 && limit > 0 {
                page.items.push(pair.card());
            }
        }
        return page;
    }
    let terms: Vec<_> = query.split_whitespace().collect();
    if terms.len() > 32 {
        return page;
    }
    let required = (1u64 << terms.len()) - 1;
    let mask = |text: &str| {
        terms
            .iter()
            .enumerate()
            .fold(0u64, |m, (i, w)| m | (u64::from(text.contains(w)) << i))
    };
    let mut base = 1;
    for (g, items) in DATA.iter().enumerate() {
        let count = pairs(items.len());
        if group.is_none_or(|n| n == g) {
            if terms.is_empty() {
                let start = offset.saturating_sub(page.total).min(count);
                for n in start..(start + limit - page.items.len()).min(count) {
                    if let Some(pair) = Pair::get(base + n) {
                        page.items.push(pair.card());
                    }
                }
                page.total += count;
            } else {
                let labels: Vec<_> = items.iter().map(|item| mask(&item.search)).collect();
                let kind = if g < 7 { STUDY } else { HABITS };
                let kinds = kind.map(|k| mask(&k.to_lowercase()));
                let mut id = base;
                for a in 0..items.len() - 1 {
                    for b in a + 1..items.len() {
                        if (labels[a] | labels[b] | kinds[(id - 1) % kinds.len()]) == required {
                            if page.total >= offset && page.items.len() < limit {
                                page.items.push(Pair { id, group: g, a, b }.card());
                            }
                            page.total += 1;
                        }
                        id += 1;
                    }
                }
            }
        }
        base += count;
    }
    page
}

impl Pair {
    fn draft(self, which: usize) -> String {
        let sides = self.sides();
        let first = sides[which];
        let second = sides[1 - which];
        let (a, b, x, y) = (first.name, second.name, first.detail, second.detail);
        let y = if x == y && self.group < TRACKS.len() {
            "What mistake might someone make, and how would you spot it?"
        } else {
            y
        };
        let body = match self.kind() {
            "Two flashcards" => format!(
                "Front 1 · {a}\nBack · Define it in your own words.\n{x}\n\nFront 2 · {b}\nBack · Give a real example.\n{y}"
            ),
            "Quick quiz" => format!(
                "1. {a} — {x}\n2. {b} — {y}\n3. Name a difference between them. Check your answers against your notes."
            ),
            "Study outline" => format!(
                "I. {a}\nKey idea and one example\nII. {b}\nKey idea and one example\nIII. What would you ask about {a} after reading about {b}?"
            ),
            "Peer lesson" => format!(
                "Explain {a} to a partner. Ask them to explain it back.\nSwitch roles for {b}.\nWrite down one idea each of you would teach differently."
            ),
            "Revision checklist" => format!(
                "□ Recall {a} from memory.\n□ Check one detail against your notes.\n□ Recall {b} without looking.\n□ Mark the harder topic for another review."
            ),
            "Worked examples" => format!(
                "{a}\nWrite a situation, an approach and the result.\n\n{b}\nTry a different situation. Which step needed the most thought?"
            ),
            "One-minute talk" => format!(
                "0–20 s · Introduce {a}.\n20–40 s · Explain {b}.\n40–60 s · End with one question about each idea."
            ),
            "First and next" => format!("First · {a}\n{x}\n\nNext · {b}\n{y}"),
            "Two-day plan" => {
                format!("Day 1 · {a}\n{x}\n\nDay 2 · {b}\n{y}\n\nWhich day felt easier?")
            }
            "Backup plan" => format!(
                "Plan A · {a}\n{x}\n\nIf that does not fit today, consider {b} instead.\n{y}"
            ),
            "Time budget" => format!(
                "{a} · Estimate the minutes needed.\n{b} · Estimate the minutes needed.\nAdd both estimates. Choose one to move if the total is too high."
            ),
            "Progress review" => format!(
                "Last time · {a}\nWhat worked? What got in the way?\n\nNext time · {b}\nWhat will you try differently?"
            ),
            "Weekly checklist" => format!(
                "□ Early in the week · {a}\n{x}\n\n□ Later in the week · {b}\n{y}\n\n□ Write down one win."
            ),
            _ => format!(
                "Start with {a}. What is the smallest possible first step?\nSave {b} for later. What could you prepare for it now?"
            ),
        };
        format!("{}\n{body}", self.kind())
    }
}

/// Retain only an allowlisted command, never the person's full utterance.
pub fn canonical(text: &str) -> &'static str {
    const STEPS: [&str; 16] = [
        "Point to Search",
        "The first one",
        "The second one",
        "A little left",
        "A little right",
        "Tap that",
        "Create draft",
        "Undo",
        "Resume",
        "Start over",
        "Expire",
        "What does this do?",
        "I’ll take over",
        "Goldy stop",
        "Blocked",
        "Unsupported",
    ];
    if let Some(s) = STEPS.iter().find(|&&s| s == text) {
        return s;
    }
    if text == "Hey Goldy, point to Search" {
        return STEPS[0];
    }
    match policy::decision(text) {
        "stop" => return "Goldy stop",
        "allow" => (),
        _ => return "Blocked",
    }
    match text
        .trim()
        .trim_end_matches(['.', '!', '?', '।'])
        .to_lowercase()
        .as_str()
    {
        "start over" | "restart" => "Start over",
        "resume" | "जारी रखो" | "আবার শুরু করো" => "Resume",
        "create draft" | "make a draft" | "draft this" | "ड्राफ्ट बनाओ" | "খসড়া বানাও" => {
            "Create draft"
        }
        "undo" | "undo that" => "Undo",
        _ => match cursor::parse(text, true) {
            Some(
                Command::Point {
                    label: Label::Search,
                }
                | Command::Show,
            ) => "Point to Search",
            Some(Command::Pick {
                ordinal: 1,
                role: None,
            }) => "The first one",
            Some(Command::Pick {
                ordinal: 2,
                role: None,
            }) => "The second one",
            Some(Command::Move {
                direction: Direction::Left | Direction::Up,
            }) => "A little left",
            Some(Command::Move {
                direction: Direction::Right | Direction::Down,
            }) => "A little right",
            Some(Command::Explain) => "What does this do?",
            Some(Command::Activate) => "Tap that",
            Some(Command::Undo) => "Undo",
            Some(Command::Yield | Command::Hide) => "I’ll take over",
            Some(Command::Stop) => "Goldy stop",
            Some(Command::Blocked) => "Blocked",
            _ => "Unsupported",
        },
    }
}
impl Frame {
    fn clear(&mut self) {
        self.choosing = false;
        self.target = None;
        self.opened = None;
    }
    fn point(&mut self, to: usize) {
        self.clear();
        self.target = Some(to);
        self.feedback = format!(
            "Pointing to {}.",
            if to == 0 {
                &self.card.left
            } else {
                &self.card.right
            }
        );
    }
    fn apply(&mut self, pair: Pair, step: &str) {
        if self.stopped {
            return;
        }
        match step {
            "Goldy stop" => {
                self.clear();
                self.paused = true;
                self.stopped = true;
                self.output.clear();
                self.feedback = "Stopped.".into();
            }
            "Start over" => {
                self.clear();
                self.output.clear();
                self.paused = false;
                self.effects = 0;
                self.feedback = "Try a different order.".into();
            }
            "I’ll take over" => {
                self.clear();
                self.paused = true;
                self.feedback = "Paused. Resume when you’re ready.".into();
            }
            "Resume" if self.paused => {
                self.paused = false;
                self.feedback = "Point again to continue.".into();
            }
            _ if self.paused => return,
            "Point to Search" => {
                self.clear();
                self.choosing = true;
                self.feedback = "Which one? Choose the first or second card.".into();
            }
            "The first one" => self.point(0),
            "The second one" => self.point(1),
            "A little left" if self.choosing || self.target == Some(1) => self.point(0),
            "A little right" if self.choosing || self.target == Some(0) => self.point(1),
            "What does this do?" if self.target.is_some() => {
                self.feedback = format!(
                    "Open this card to make it the first part of your {}. Nothing is sent.",
                    self.card.kind.to_lowercase()
                );
            }
            "Tap that" if self.target.is_some() && self.opened.is_none() => {
                self.opened = self.target;
                self.effects += 1;
                self.feedback = "Card open. Create a draft to use both cards in this order.".into();
            }
            "Create draft" if self.opened.is_some() && self.output.is_empty() => {
                self.output = pair.draft(self.opened.unwrap_or_default());
                self.effects += 1;
                self.clear();
                self.feedback = "Local draft ready. Undo to try a different order.".into();
            }
            "Undo" if !self.output.is_empty() => {
                self.clear();
                self.output.clear();
                self.effects += 1;
                self.feedback = "Draft removed. Choose the first card again.".into();
            }
            "Expire" => {
                self.clear();
                self.feedback = "The selection expired. Point again.".into();
            }
            _ => {
                self.clear();
                self.feedback = match step {
                    "Blocked" => "That request is unavailable in practice.",
                    "Tap that" | "Create draft" => "Point again before trying that step.",
                    _ => "No selection. Try “Point to Search”.",
                }
                .into();
            }
        }
        self.next = if self.stopped {
            ""
        } else if self.paused {
            "Resume"
        } else if !self.output.is_empty() {
            "Undo"
        } else if self.opened.is_some() {
            "Create draft"
        } else if self.target.is_some() {
            "Tap that"
        } else if self.choosing {
            "A little left"
        } else {
            "Hey Goldy, point to Search"
        }
        .into();
    }
}

pub fn play(id: usize, commands: &[String]) -> Option<Frame> {
    if commands.len() > 48 || commands.iter().any(|s| s.len() > 1024) {
        return None;
    }
    let pair = Pair::get(id)?;
    let [a, b] = pair.sides();
    let mut frame = Frame {
        card: pair.card(),
        left_detail: a.detail.into(),
        right_detail: b.detail.into(),
        target: None,
        choosing: false,
        opened: None,
        output: String::new(),
        feedback: "Choose which card to start with.".into(),
        next: "Hey Goldy, point to Search".into(),
        paused: false,
        stopped: false,
        effects: 0,
    };
    for command in commands {
        frame.apply(pair, canonical(command));
        if frame.stopped {
            break;
        }
    }
    Some(frame)
}

/// Zero opens the browser. A positive ID always opens an unselected pair.
pub fn destination(raw: &str) -> Option<usize> {
    if raw.len() > 160 || raw.chars().any(char::is_control) || policy::decision(raw) != "allow" {
        return None;
    }
    let value = crate::assistant::strip_wake(raw)
        .trim_end_matches(['.', '!', '।'])
        .trim()
        .to_lowercase();
    if matches!(
        value.as_str(),
        "explore tasks"
            | "show practice tasks"
            | "open cursor practice"
            | "अभ्यास दिखाओ"
            | "অনুশীলন দেখাও"
    ) {
        return Some(0);
    }
    let digits = [
        "try task ",
        "open task ",
        "open exercise ",
        "try exercise ",
        "अभ्यास ",
        "অনুশীলন ",
    ]
    .iter()
    .find_map(|p| value.strip_prefix(p))?;
    let digits = digits.strip_prefix('#').unwrap_or(digits);
    let mut n = 0usize;
    if !(1..=5).contains(&digits.chars().count()) {
        return None;
    }
    for c in digits.chars() {
        let d = match c {
            '0'..='9' => c as u32 - '0' as u32,
            '०'..='९' => c as u32 - '०' as u32,
            '০'..='৯' => c as u32 - '০' as u32,
            _ => return None,
        };
        if n == 0 && d == 0 {
            return None;
        }
        n = n * 10 + d as usize;
    }
    (n <= TOTAL).then_some(n)
}
