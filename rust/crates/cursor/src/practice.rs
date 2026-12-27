//! The practice lesson owns only a fictional screen. It has no adapter parameter to misuse.
use crate::{Command, Direction, LIFETIME_MS, Label, Mark, grammar::payload, parse, safety};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PracticeTarget {
    Center,
    Library,
    Notes,
    FirstResult,
    SecondResult,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Lesson {
    pub target: Option<PracticeTarget>,
    pub choosing: bool,
    pub field: Option<PracticeTarget>,
    pub draft: String,
    pub page: u8,
    pub visible: [String; 2],
    pub opened: Option<String>,
    pub paused: bool,
    pub feedback: String,
    pub mark: Mark,
    pub white: bool,
    pub effects: u32,
    pub next: String,
}
impl Default for Lesson {
    fn default() -> Self {
        Self {
            target: None,
            choosing: false,
            field: None,
            draft: String::new(),
            page: 0,
            visible: ["Sunlight and leaves".into(), "How plants make food".into()],
            opened: None,
            paused: false,
            feedback: "Try “Show the cursor” to begin.".into(),
            mark: Mark::None,
            white: false,
            effects: 0,
            next: "Show the cursor".into(),
        }
    }
}
impl Lesson {
    fn refresh(&mut self) {
        use PracticeTarget::*;
        let results = if self.draft.to_lowercase().contains("respiration") {
            [
                ["How plants use sugar", "Oxygen and energy"],
                ["Cellular respiration", "Compare day and night"],
            ]
        } else {
            [
                ["Sunlight and leaves", "How plants make food"],
                ["Chlorophyll", "A leaf diagram"],
            ]
        };
        self.visible = results[usize::from(self.page == 1)].map(String::from);
        self.next = match self.target {
            _ if self.paused => "Resume",
            _ if self.choosing => "The second one",
            None if self.draft.is_empty() => "Show the cursor",
            Some(Center) => "Point to Search",
            Some(Notes) if self.field.is_none() => "No, the one above",
            Some(Library) if self.field.is_none() => "Tap it",
            _ if self.field.is_some() && self.draft.is_empty() => "Type photosynthesis",
            _ if self.draft == "photosynthesis" && self.field.is_some() => {
                "Replace it with plant respiration"
            }
            Some(SecondResult) => "Open that result",
            _ if self.opened.is_some() => "Start over",
            _ if !self.draft.is_empty() && self.page == 0 => "Scroll down a little",
            _ => "Show me the second result",
        }
        .into();
    }
    fn point(&mut self, target: Option<PracticeTarget>, hint: impl Into<String>) {
        self.target = target;
        self.field = None;
        self.choosing = false;
        self.mark = Mark::None;
        self.feedback = hint.into();
    }
    fn changed(&mut self) {
        self.effects = self.effects.saturating_add(1);
    }
}

/// This live state is intentionally not serializable. A new session always starts detached.
pub struct Practice {
    owner: String,
    state: Lesson,
    selection_at: Option<u64>,
    last_id: u64,
    last_time: u64,
    previous: Option<String>,
    redo: Option<String>,
    closed: bool,
}

impl Practice {
    pub fn new(owner: &str) -> Self {
        let mut practice = Self {
            owner: owner.into(),
            state: Lesson::default(),
            selection_at: None,
            last_id: 0,
            last_time: 0,
            previous: None,
            redo: None,
            closed: false,
        };
        if !safety::valid_owner(owner) {
            practice.close();
        }
        practice
    }
    pub fn state(&self) -> &Lesson {
        &self.state
    }
    pub fn close(&mut self) {
        self.closed = true;
        self.state = Lesson {
            feedback: "Stopped.".into(),
            paused: true,
            next: String::new(),
            ..Lesson::default()
        };
        self.selection_at = None;
        self.previous = None;
        self.redo = None;
    }
    pub fn expire(&mut self, now_ms: u64) -> bool {
        if self.closed {
            return false;
        }
        if self
            .selection_at
            .is_some_and(|start| now_ms < start || now_ms - start >= LIFETIME_MS)
        {
            self.state.point(None, "Point again to continue.");
            self.state.refresh();
            self.selection_at = None;
            self.previous = None;
            self.redo = None;
            true
        } else {
            false
        }
    }
    pub fn waiting(&self, owner: &str, now_ms: u64) -> bool {
        !self.closed
            && owner == self.owner
            && !self.state.paused
            && self
                .selection_at
                .is_some_and(|t| now_ms >= t && now_ms - t < LIFETIME_MS)
    }
    pub fn step(&mut self, account: &str, id: u64, text: &str, now_ms: u64) -> Lesson {
        use Command::*;
        use PracticeTarget::*;
        if account != self.owner || now_ms < self.last_time {
            self.close();
        }
        if self.closed || id <= self.last_id {
            return self.state.clone();
        }
        self.last_id = id;
        self.last_time = now_ms;
        self.expire(now_ms);
        let command = parse(text, true);
        if command == Some(Stop) {
            self.close();
            return self.state.clone();
        }
        let raw = if safety::malformed(text) {
            String::new()
        } else {
            payload(text)
        };
        let q = raw.to_lowercase();
        let s = &mut self.state;
        match command {
            _ if q == "start over" => {
                self.previous = None;
                self.redo = None;
                *s = Lesson::default();
            }
            Some(Yield) if q != "clear everything" => {
                s.point(None, "Paused. Your draft is here.");
                s.paused = true;
            }
            _ if q == "resume" => {
                s.paused = false;
                s.feedback = "Ready. Point to a control.".into();
            }
            _ if s.paused => {
                s.feedback = "Say “Resume” when you’re ready.".into();
            }
            Some(Hide | Yield) => s.point(None, "Cursor hidden."),
            Some(Show | Position { x: 1, y: 1 }) => s.point(Some(Center), "Here’s the cursor."),
            Some(Point {
                label: Label::Search,
            }) => {
                s.point(None, "Which one? Say “first” or “second”.");
                s.choosing = true;
            }
            Some(Pick {
                ordinal: 2,
                role: None,
            }) if s.choosing => s.point(Some(Notes), "Search in Notes."),
            Some(Pick {
                ordinal: 1,
                role: None,
            }) if s.choosing || s.target == Some(Notes) => {
                s.point(Some(Library), "Search in Library.")
            }
            // The two boxes are staggered. Horizontal corrections disambiguate
            // them as well as up/down, and never inherit the old edit focus.
            Some(Move {
                direction: Direction::Left,
            }) if s.choosing || s.target == Some(Notes) => {
                s.point(Some(Library), "Search in Library.")
            }
            Some(Move {
                direction: Direction::Right,
            }) if s.choosing || s.target == Some(Library) => {
                s.point(Some(Notes), "Search in Notes.")
            }
            Some(Move {
                direction: Direction::Left | Direction::Right,
            }) => s.point(None, "No other box there. Point to Search again."),
            Some(Move {
                direction: Direction::Up,
            }) if s.target == Some(Notes) => s.point(Some(Library), "Search in Library."),
            Some(Move {
                direction: Direction::Down,
            }) if s.target == Some(Library) => s.point(Some(Notes), "Search in Notes."),
            Some(Explain) => {
                s.feedback = match s.target {
                    Some(Library | Notes) => {
                        "This search box lets you draft a topic. It won’t send anything."
                    }
                    Some(FirstResult | SecondResult) => "Opens a sample lesson on this phone.",
                    _ => "Choose a numbered item first.",
                }
                .into()
            }
            Some(Activate) if matches!(s.target, Some(Library | Notes)) => {
                s.field = s.target;
                s.changed();
                s.feedback = "Sample box selected. Try “Type photosynthesis”.".into();
            }
            Some(Edit { text, replace }) => {
                let append = q.starts_with("append ") || q.starts_with("insert ");
                let value = if !replace && append && !s.draft.is_empty() {
                    format!("{} {text}", s.draft)
                } else {
                    text
                };
                self.edit(value, History::Save);
            }
            Some(Undo) if self.previous.is_some() => {
                self.edit(self.previous.clone().unwrap_or_default(), History::Undo)
            }
            Some(Redo) if self.redo.is_some() => {
                self.edit(self.redo.clone().unwrap_or_default(), History::Redo)
            }
            Some(Scroll { .. } | SearchNow) => {
                let page = u8::from(matches!(command, Some(Scroll { forward: true })));
                if s.page != page {
                    s.changed();
                }
                s.page = page;
                s.opened = None;
                s.point(
                    None,
                    if page == 1 {
                        "Showing sample results 3 and 4."
                    } else {
                        "Showing sample results 1 and 2."
                    },
                );
            }
            Some(Pick {
                ordinal: ordinal @ (1 | 2),
                role: Some(Label::Result),
            }) => {
                let result = if ordinal == 1 {
                    FirstResult
                } else {
                    SecondResult
                };
                s.point(
                    Some(result),
                    format!("Pointing to “{}”.", s.visible[(ordinal - 1) as usize]),
                );
            }
            Some(OpenResult) if matches!(s.target, Some(FirstResult | SecondResult)) => {
                let title = s.visible[usize::from(s.target == Some(SecondResult))].clone();
                s.point(None, format!("Opened “{title}” here."));
                s.opened = Some(title);
                s.changed();
            }
            Some(Annotate { mark: Mark::White }) => s.white = true,
            Some(Annotate { mark }) if s.target.is_some() => {
                s.mark = mark;
                s.feedback = "Hint updated.".into();
            }
            Some(Options) => {
                s.feedback = "Point to Search, choose a number, or scroll down.".into()
            }
            Some(Blocked) => s.feedback = "Use a short sample without private details.".into(),
            _ => {
                s.feedback = "Try one step at a time. This lesson only changes sample items.".into()
            }
        }
        self.state.refresh();
        self.selection_at = (self.state.target.is_some() || self.state.choosing).then_some(now_ms);
        self.state.clone()
    }
    fn edit(&mut self, value: String, history: History) {
        let s = &mut self.state;
        if s.field.is_none() || s.field != s.target {
            s.feedback = "Point to a search box and say “Tap it” first.".into();
            return;
        }
        if !safety::safe_draft(&value) {
            s.feedback = "Use a short sample without private details.".into();
            return;
        }
        let old = std::mem::replace(&mut s.draft, value);
        match history {
            History::Undo => {
                self.redo = Some(old);
                self.previous = None;
            }
            History::Redo | History::Save => {
                self.previous = Some(old);
                self.redo = None;
            }
        }
        s.page = 0;
        s.opened = None;
        s.changed();
        s.feedback = "Sample draft updated. Nothing was sent.".into();
    }
}
enum History {
    Save,
    Undo,
    Redo,
}

pub fn simulate(commands: &[String]) -> Vec<Lesson> {
    let mut practice = Practice::new("demo");
    commands
        .iter()
        .enumerate()
        .map(|(index, text)| {
            let id = index as u64 + 1;
            practice.step("demo", id, text, id.saturating_mul(1_000))
        })
        .collect()
}
