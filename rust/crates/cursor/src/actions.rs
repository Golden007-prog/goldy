use crate::{App, CONFIRM_MS, Command, LIFETIME_MS, Label, Mode, Screen, Selection, Step, safety};
use std::collections::VecDeque;

/// A short in-memory ledger. Sessions also require increasing IDs to reject a late
/// duplicate even after the ring rotates.
#[derive(Default)]
pub struct Dispatch {
    consumed: VecDeque<(String, u64)>,
}
impl Dispatch {
    pub fn claim(&mut self, owner: &str, id: u64) -> bool {
        if id == 0
            || !safety::valid_owner(owner)
            || self
                .consumed
                .iter()
                .any(|(account, prior)| owner == account && *prior == id)
        {
            return false;
        }
        if self.consumed.len() == 48 {
            self.consumed.pop_front();
        }
        self.consumed.push_back((owner.to_owned(), id));
        true
    }
}

/// A request accepted by an OS is not evidence of its outcome. These checks never
/// perform actions. The native observer requires two matching post-action frames.
pub struct Evidence {
    selected: Selection,
    command: Command,
    revision: u64,
    started_ms: u64,
}
impl Evidence {
    pub fn new(selected: Selection, command: Command, revision: u64, started_ms: u64) -> Self {
        Self {
            selected,
            command,
            revision,
            started_ms,
        }
    }
    pub fn valid(&self, now_ms: u64, revision: u64) -> bool {
        self.revision == revision
            && self
                .selected
                .current(self.started_ms, &self.selected.screen)
            && now_ms
                .checked_sub(self.started_ms)
                .is_some_and(|age| age <= CONFIRM_MS)
    }
    pub(crate) fn same_window(&self, screen: &Screen) -> bool {
        let before = &self.selected.screen;
        before.same_window(screen)
            && before.viewport == screen.viewport
            && screen.content_version >= before.content_version
    }
    pub fn observed(
        &self,
        now_ms: u64,
        revision: u64,
        screen: &Screen,
        draft_matches: bool,
    ) -> Option<Step> {
        use Command::*;
        let before = &self.selected.screen;
        let target = &self.selected.target;
        if !self.valid(now_ms, revision)
            || !screen.valid()
            || before.app != App::Fixture
            || before.mode != Mode::Direct
            || !self.same_window(screen)
        {
            return None;
        }
        let first_row = |s: &Screen| {
            s.ordered()
                .into_iter()
                .find(|t| t.label == Label::Result)
                .cloned()
        };
        let (after, msg) = match &self.command {
            Scroll { forward } => {
                let from = first_row(before)?.row_number()?;
                let next = first_row(screen)?;
                let to = next.row_number()?;
                if (*forward && to <= from) || (!*forward && to >= from) {
                    return None;
                }
                (next, "List moved.".to_owned())
            }
            SearchNow if target.label == Label::Query && before.unique(Label::Find).is_some() => {
                (first_row(screen)?, "Search results.".to_owned())
            }
            Edit { .. }
                if target.label == Label::Query
                    && screen.unique(Label::Query)? == target
                    && draft_matches =>
            {
                (target.clone(), "Draft updated. Nothing sent.".to_owned())
            }
            Activate
            | Direct {
                label: Label::Search,
            } if target.label == Label::Search && draft_matches => (
                screen.unique(Label::Query)?.clone(),
                "Search field ready.".to_owned(),
            ),
            Activate
            | OpenResult
            | Direct {
                label: Label::Result,
            } if target.label == Label::Result => {
                let wanted = target.row_number()?;
                if screen.result_number != Some(wanted) {
                    return None;
                }
                (
                    screen.viewport.midpoint()?,
                    format!("Opened result {wanted}."),
                )
            }
            _ => return None,
        };
        let next = Selection::new(screen, &after, now_ms);
        next.current(now_ms, screen).then_some(Step::Highlight {
            selection: next,
            message: msg,
        })
    }
}

/// A draft lease belongs to a verified empty Home field. Only an exact compare-and-set
/// can change it. A manual edit or loss of focus invalidates the lease permanently.
pub struct CursorDraft {
    selection: Selection,
    revision: u64,
    started_ms: u64,
    expected: String,
    undo: Option<String>,
    redo: Option<String>,
    valid: bool,
    last_request: u64,
}
impl CursorDraft {
    pub fn new(selection: Selection, revision: u64, started_ms: u64) -> Option<Self> {
        let screen = &selection.screen;
        if screen.app != App::Goldy
            || screen.mode != Mode::Direct
            || !selection.current(started_ms, screen)
            || screen.unique(Label::Search)? != &selection.target
            || !selection.actionable()
        {
            return None;
        }
        Some(Self {
            selection,
            revision,
            started_ms,
            expected: String::new(),
            undo: None,
            redo: None,
            valid: true,
            last_request: 0,
        })
    }
    pub fn active(&self, now_ms: u64, generation: u64) -> bool {
        self.valid
            && self.revision == generation
            && now_ms
                .checked_sub(self.started_ms)
                .is_some_and(|age| age < LIFETIME_MS)
    }
    pub fn apply(
        &mut self,
        screen: &Screen,
        command: &Command,
        generation: u64,
        now_ms: u64,
        request: u64,
        replace: impl FnOnce(&str, &str, &str) -> bool,
    ) -> bool {
        if !self.active(now_ms, generation)
            || request <= self.last_request
            || !screen.valid()
            || !self.selection.screen.same_window(screen)
        {
            return false;
        }
        // Focusing the keyboard may change the viewport. Require the same bound editor
        // and verify current contents, focus and composition state atomically in the host.
        let Some(field) = screen.unique(Label::Search) else {
            return false;
        };
        if field.identity != self.selection.target.identity || !screen.clear_target(field) {
            return false;
        }
        self.last_request = request;
        let next = match command {
            Command::Undo => self.undo.clone(),
            Command::Redo => self.redo.clone(),
            Command::Edit { text, replace }
                if !text.trim().is_empty() && safety::safe_draft(text) =>
            {
                Some(if *replace || self.expected.is_empty() {
                    text.clone()
                } else {
                    format!("{} {text}", self.expected)
                })
            }
            _ => None,
        };
        let Some(value) = next.filter(|value| safety::safe_draft(value)) else {
            return false;
        };
        if !replace(&field.identity, &self.expected, &value) {
            self.valid = false;
            return false;
        }
        let old = std::mem::replace(&mut self.expected, value);
        if *command == Command::Undo {
            self.redo = Some(old);
            self.undo = None;
        } else {
            self.undo = Some(old);
            self.redo = None;
        }
        true
    }
}
