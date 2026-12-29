//! Deterministic offline replay of the real session on two fake controls, a bounded
//! editor and a recycled list. Never creates a platform permission or calls an OS API.
use crate::{
    Adapter, App, Appearance, CursorSession, Effect, Feedback, Label, Mode, Options, Rect, Request,
    Screen, Selection, Source, Status, Target, native::Frame, safety,
};
use serde::Serialize;

const LAB: &str = "cursor-lab";
const LIST: u64 = 41;
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Scene {
    Choices,
    Editor,
    Results,
    Detail,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct ReplayFrame {
    pub scene: Scene,
    pub feedback: Feedback,
    pub tip: Option<(i32, i32)>,
    pub choices: Vec<(i32, i32)>,
    pub target: Option<Label>,
    pub chosen_search: Option<u8>,
    pub draft_length: usize,
    pub first_row: Option<u8>,
    pub opened: Option<u8>,
    pub effects: u32,
}

struct Lab {
    now: u64,
    mode: Mode,
    scene: Scene,
    drawn: Option<Target>,
    chosen_search: Option<u8>,
    draft: String,
    first: u8,
    opened: Option<u8>,
    effects: u32,
}
impl Lab {
    fn new(mode: Mode) -> Self {
        Self {
            now: 0,
            mode,
            scene: Scene::Choices,
            drawn: None,
            chosen_search: None,
            draft: String::new(),
            first: 1,
            opened: None,
            effects: 0,
        }
    }
    fn screen(&self) -> Screen {
        let row = |label, identity: &str, n: i32| {
            let y = 424 + 232 * n;
            Target::new(label, identity, Rect::new(40, y, 1040, y + 180))
        };
        let targets = match self.scene {
            Scene::Choices => vec![
                row(Label::Search, "search_top", 0),
                row(Label::Search, "search_bottom", 1),
            ],
            Scene::Editor => vec![
                row(Label::Query, "query", 0),
                row(Label::Find, "run_search", 1),
            ],
            Scene::Results => (0..5)
                .map(|i| {
                    row(
                        Label::Result,
                        &format!("row:{i}:{}", self.first + i),
                        i32::from(i),
                    )
                })
                .collect(),
            Scene::Detail => Vec::new(),
        };
        Screen {
            owner: LAB.into(),
            app: App::Fixture,
            mode: self.mode,
            window_id: 3,
            targets,
            viewport: Rect::new(0, 84, 1080, 2336),
            density: 3.,
            display_id: 0,
            rotation: 0,
            rtl: false,
            content_version: self.effects.into(),
            result_number: self.opened,
        }
    }
    fn display(&self, feedback: Feedback, choice: Option<&Selection>) -> ReplayFrame {
        ReplayFrame {
            scene: self.scene,
            feedback,
            tip: self.drawn.as_ref().map(Target::center),
            choices: choice
                .map(|s| s.choices.iter().map(Target::center).collect())
                .unwrap_or_default(),
            target: self.drawn.as_ref().map(|t| t.label),
            chosen_search: self.chosen_search,
            draft_length: self.draft.chars().count(),
            first_row: (self.scene == Scene::Results).then_some(self.first),
            opened: self.opened,
            effects: self.effects,
        }
    }
}
impl Adapter for Lab {
    fn now_ms(&self) -> u64 {
        self.now
    }
    fn snapshot(&mut self) -> Option<Frame> {
        // This frame is wholly local. No outside package, class or screen is accepted.
        Some(Frame {
            screen: self.screen(),
            scroll_id: (self.scene == Scene::Results).then_some(LIST),
            covered: Vec::new(),
        })
    }
    fn draw(&mut self, selection: &Selection, _prefs: Appearance, _message: &str) -> bool {
        if !selection.current(self.now, &self.screen()) {
            return false;
        }
        self.drawn = Some(selection.target.clone());
        true
    }
    fn clear(&mut self) {
        self.drawn = None;
    }
    fn aligned(&self, target: &Target) -> bool {
        self.drawn.as_ref() == Some(target)
    }
    fn drawn_tip(&self) -> Option<(i32, i32)> {
        self.drawn.as_ref().map(Target::center)
    }
    fn focused_editor_matches(&self, field: &Target, expected: &str) -> bool {
        self.scene == Scene::Editor
            && self.screen().unique(Label::Query) == Some(field)
            && self.draft == expected
    }
    fn perform(&mut self, screen: &Screen, effect: Effect<'_>) -> bool {
        if screen != &self.screen() || self.mode != Mode::Direct {
            return false;
        }
        match effect {
            Effect::Click(target)
                if self.scene == Scene::Choices && screen.clear_target(target) =>
            {
                self.chosen_search = Some(match target.identity.as_str() {
                    "search_top" => 1,
                    "search_bottom" => 2,
                    _ => return false,
                });
                self.scene = Scene::Editor;
            }
            Effect::SetDraft {
                identity: "query",
                expected,
                value,
            } if self.scene == Scene::Editor
                && self.draft == expected
                && safety::safe_draft(value) =>
            {
                self.draft = value.into();
            }
            Effect::Find {
                editor,
                button,
                expected,
            } if self.focused_editor_matches(editor, expected)
                && !expected.trim().is_empty()
                && screen.unique(Label::Find) == Some(button) =>
            {
                self.scene = Scene::Results;
            }
            Effect::Scroll {
                list_id: LIST,
                forward,
            } if self.scene == Scene::Results => {
                if forward && self.first < 36 {
                    self.first += 5;
                } else if !forward && self.first > 1 {
                    self.first -= 5;
                } else {
                    return false;
                }
            }
            Effect::Click(target)
                if self.scene == Scene::Results
                    && screen.clear_target(target)
                    && target.label == Label::Result
                    && target.row_number().is_some() =>
            {
                self.scene = Scene::Detail;
                self.opened = target.row_number();
            }
            _ => return false,
        }
        self.effects = self.effects.saturating_add(1);
        true
    }
}

/// Exercise the session's command, generation, effect, receipt and pointer paths.
/// All credentials and UI outcomes in this synthetic world are isolated to `Lab`.
pub fn replay(commands: &[String], mode: Mode) -> Vec<ReplayFrame> {
    let mut host = Lab::new(mode);
    let mut session = CursorSession::new(LAB);
    let settings = Options::default()
        .with(App::Goldy, Mode::Guide)
        .with(App::Fixture, mode);
    session.configure(LAB, settings, Appearance::default(), &mut host);
    let mut output = Vec::new();
    for (index, text) in commands.iter().enumerate() {
        let id = index as u64 + 1;
        host.now = id.saturating_mul(1_000);
        let sample = |owner: &str, request_id: u64| owner == LAB && request_id == id;
        let request = Request {
            owner: LAB,
            id,
            revision: session.revision(),
            captured_ms: host.now,
            text,
            source: Source::Voice(&sample),
        };
        let mut feedback = session.execute(request, &mut host);
        for _ in 0..2 {
            if feedback.status != Status::Pending {
                break;
            }
            host.now = host.now.saturating_add(200);
            feedback = session.observe(feedback.revision, &mut host);
        }
        let stopped = feedback.status == Status::Stopped;
        output.push(host.display(feedback, session.selection()));
        if stopped {
            break;
        }
    }
    output
}
