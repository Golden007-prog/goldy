//! Main-thread orchestration for a native host. Sessions and effects cannot be
//! deserialized. The JSON bridge can exercise only an isolated sample adapter.
use crate::{
    App, Appearance, Command, CursorDraft, Dispatch, Evidence, Label, Mode, Options, Screen,
    Selection, Speed, Step, Target, native::Frame, parse, policy, resolve, safety,
};
use serde::Serialize;

/// Host entry points supply a complete typed request or a callback that rechecks the
/// account-bound, full-command voice ticket. A wake acknowledgment is not a ticket.
pub enum Source<'a> {
    Typed,
    Voice(&'a dyn Fn(&str, u64) -> bool),
}
pub struct Request<'a> {
    pub owner: &'a str,
    pub id: u64,
    /// Capture this at the start of input, before any asynchronous operation.
    pub revision: u64,
    pub captured_ms: u64,
    pub text: &'a str,
    pub source: Source<'a>,
}
impl Request<'_> {
    fn permitted(&self, now: u64) -> bool {
        now.checked_sub(self.captured_ms)
            .is_some_and(|age| age <= 8_000)
            && match self.source {
                Source::Typed => true,
                Source::Voice(still_verified) => still_verified(self.owner, self.id),
            }
    }
}

/// Deliberately no coordinate, arbitrary label, clipboard, Enter, Send or gesture effect.
pub enum Effect<'a> {
    Click(&'a Target),
    SetDraft {
        identity: &'a str,
        expected: &'a str,
        value: &'a str,
    },
    Find {
        editor: &'a Target,
        button: &'a Target,
        expected: &'a str,
    },
    Scroll {
        list_id: u64,
        forward: bool,
    },
}

/// Trusted host contract. Implementations must create fresh Frames on the UI thread,
/// validate the exact target again at effect time and call its semantic action once.
/// `perform` must compare the expected value and prove focused, ordinary, non-composing
/// text before editing. A successful SetDraft in Goldy must confirm the resulting text.
/// `draw` is noninteractive, `clear` cancels all presentation work.
pub trait Adapter {
    fn now_ms(&self) -> u64;
    fn snapshot(&mut self) -> Option<Frame>;
    fn draw(&mut self, selection: &Selection, appearance: Appearance, message: &str) -> bool;
    fn aligned(&self, target: &Target) -> bool;
    fn clear(&mut self);
    fn perform(&mut self, screen: &Screen, effect: Effect<'_>) -> bool;
    fn focused_editor_matches(&self, _field: &Target, _expected: &str) -> bool {
        false
    }
    fn drawn_tip(&self) -> Option<(i32, i32)> {
        None
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Status {
    Highlight,
    Pending,
    Confirmed,
    Requested,
    Blocked,
    Ignored,
    Hidden,
    Yielded,
    Stopped,
}
#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct Feedback {
    pub status: Status,
    pub message: String,
    pub revision: u64,
}

struct Pending {
    evidence: Evidence,
    draft: Option<String>,
    expected: Option<(Screen, u64)>,
}

/// One ephemeral cursor, scoped to exactly one signed-in owner. Drop on sign-out.
/// Call `cancel` synchronously on touch takeover, permission loss, lock, interrupted
/// speech, camera or call activation, unexpected focus/layout changes and teardown.
pub struct CursorSession {
    owner: String,
    options: Options,
    appearance: Appearance,
    revision: u64,
    last_request: u64,
    dispatch: Dispatch,
    selected: Option<Selection>,
    pending: Option<Pending>,
    draft: Option<CursorDraft>,
    fixture_draft: Option<String>,
    stopped: bool,
}
impl CursorSession {
    pub fn new(owner: &str) -> Self {
        Self {
            owner: owner.to_owned(),
            options: Options::default(),
            appearance: Appearance::default(),
            revision: 0,
            last_request: 0,
            dispatch: Dispatch::default(),
            selected: None,
            pending: None,
            draft: None,
            fixture_draft: None,
            stopped: !safety::valid_owner(owner),
        }
    }
    pub fn revision(&self) -> u64 {
        self.revision
    }
    pub fn selection(&self) -> Option<&Selection> {
        self.selected.as_ref()
    }
    pub fn appearance(&self) -> Appearance {
        self.appearance
    }
    pub fn active(&self, now: u64) -> bool {
        !self.stopped
            && (self
                .draft
                .as_ref()
                .is_some_and(|d| d.active(now, self.revision))
                || self
                    .pending
                    .as_ref()
                    .is_some_and(|p| p.evidence.valid(now, self.revision))
                || self
                    .selected
                    .as_ref()
                    .is_some_and(|s| s.current(now, &s.screen)))
    }
    /// Settings must come from trusted account storage or explicit settings UI,
    /// never from speech, an assistant proposal or untrusted JSON.
    pub fn configure(
        &mut self,
        owner: &str,
        options: Options,
        appearance: Appearance,
        host: &mut impl Adapter,
    ) -> bool {
        self.cancel(host);
        if owner != self.owner || self.stopped {
            self.stopped = true;
            return false;
        }
        self.options = options;
        self.appearance = appearance;
        true
    }
    pub fn cancel(&mut self, host: &mut impl Adapter) {
        self.revision = self.revision.saturating_add(1);
        self.stopped |= self.revision == u64::MAX;
        self.selected = None;
        self.pending = None;
        self.draft = None;
        self.fixture_draft = None;
        host.clear();
    }
    pub fn stop(&mut self, host: &mut impl Adapter) {
        self.cancel(host);
        self.stopped = true;
    }
    fn feedback(&self, status: Status, message: impl Into<String>) -> Feedback {
        Feedback {
            status,
            message: message.into(),
            revision: self.revision,
        }
    }
    fn end(
        &mut self,
        status: Status,
        message: impl Into<String>,
        host: &mut impl Adapter,
    ) -> Feedback {
        self.cancel(host);
        self.feedback(status, message)
    }
    fn refuse(&mut self, reason: &str, host: &mut impl Adapter) -> Feedback {
        self.end(Status::Blocked, reason, host)
    }
    fn accepts(&self, frame: &Frame) -> bool {
        let s = &frame.screen;
        !self.stopped && s.owner == self.owner && s.valid() && self.options.mode(s.app) == s.mode
    }
    /// No idle polling required. The platform can schedule one expiry callback
    /// for this revision. A superseded callback cannot clear a later cursor.
    pub fn expire(&mut self, revision: u64, host: &mut impl Adapter) -> bool {
        if revision != self.revision
            || self.stopped
            || (self.selected.is_none() && self.pending.is_none() && self.draft.is_none())
            || self.active(host.now_ms())
        {
            return false;
        }
        self.cancel(host);
        true
    }
    fn display(
        &mut self,
        selection: Selection,
        message: String,
        draft: Option<String>,
        status: Status,
        host: &mut impl Adapter,
    ) -> Feedback {
        // The host replaces the old drawing from its current tip in one UI transaction.
        self.revision = self.revision.saturating_add(1);
        self.pending = None;
        self.draft = None;
        self.fixture_draft = None;
        self.selected = None;
        if self.revision == u64::MAX
            || !selection.current(host.now_ms(), &selection.screen)
            || !host.draw(&selection, self.appearance, &message)
        {
            return self.refuse(policy::UNAVAILABLE, host);
        }
        self.selected = Some(selection);
        self.fixture_draft = draft;
        self.feedback(status, message)
    }
    pub fn execute(&mut self, request: Request<'_>, host: &mut impl Adapter) -> Feedback {
        use Command::*;
        if self.stopped || self.owner != request.owner {
            self.stop(host);
            return self.feedback(Status::Blocked, policy::STALE);
        }
        let now = host.now_ms();
        if request.id <= self.last_request
            || request.revision != self.revision
            || !self.dispatch.claim(request.owner, request.id)
        {
            return self.feedback(Status::Ignored, "Request expired.");
        }
        self.last_request = request.id;
        if !request.permitted(now) {
            return self.refuse(policy::STALE, host);
        }
        let Some(command) = parse(request.text, self.active(now)) else {
            return self.refuse(policy::MANUAL, host);
        };
        match &command {
            Stop => {
                self.stop(host);
                return self.feedback(Status::Stopped, policy::STOPPED);
            }
            Hide => return self.end(Status::Hidden, "Cursor hidden.", host),
            Yield => return self.end(Status::Yielded, "You’re in control.", host),
            Blocked => return self.refuse(policy::BLOCKED, host),
            Unsupported => return self.refuse(policy::MANUAL, host),
            FontHelp => {
                return self.end(
                    Status::Hidden,
                    "Open Settings, then Display and Font size. Move the size slider right.",
                    host,
                );
            }
            _ => (),
        }
        if self.pending.is_some()
            || self
                .selected
                .as_ref()
                .is_some_and(|s| request.captured_ms < s.since_ms)
            || self
                .draft
                .as_ref()
                .is_some_and(|d| !d.active(request.captured_ms, self.revision))
        {
            return self.refuse(policy::STALE, host);
        }
        if !self.options.enabled() {
            return self.refuse("Turn on Goldy Cursor in Voice, then Cursor.", host);
        }
        let Some(frame) = host.snapshot().filter(|frame| self.accepts(frame)) else {
            return self.refuse(policy::UNAVAILABLE, host);
        };
        let screen = &frame.screen;
        if matches!(request.source, Source::Typed)
            && screen.app != App::Goldy
            && !matches!(command, Point { .. } | Show | Grid)
        {
            return self.refuse(policy::MANUAL, host);
        }
        if !request.permitted(host.now_ms()) {
            return self.refuse(policy::STALE, host);
        }
        if self.draft.is_some() && matches!(command, Edit { .. } | Undo | Redo) {
            return self.edit_home(&request, &frame, &command, host);
        }
        if command == Slower
            && self
                .selected
                .as_ref()
                .is_some_and(|s| s.current(now, screen))
        {
            self.appearance.speed = Speed::Slow;
        }
        if command == Freeze
            && self
                .selected
                .as_ref()
                .is_some_and(|s| s.current(now, screen))
        {
            let Some((x, y)) = host.drawn_tip() else {
                return self.refuse(policy::STALE, host);
            };
            let Some(tip) = screen.viewport.point(x, y) else {
                return self.refuse(policy::STALE, host);
            };
            return self.display(
                Selection::new(screen, &tip, now),
                "Paused here.".into(),
                None,
                Status::Highlight,
                host,
            );
        }
        let step = resolve(
            &command,
            self.selected.as_ref(),
            screen,
            host.now_ms(),
            &self.appearance,
        );
        match step {
            Step::End { message } => self.refuse(&message, host),
            Step::Highlight { selection, message } => {
                let draft = self.fixture_draft.take().filter(|_| {
                    self.selected
                        .as_ref()
                        .is_some_and(|s| s.current(now, screen))
                });
                self.display(selection, message, draft, Status::Highlight, host)
            }
            Step::Activate { selection } | Step::Change { selection, .. } => {
                self.dispatch(&request, &command, &selection, &frame, host)
            }
        }
    }

    fn edit_home(
        &mut self,
        req: &Request<'_>,
        frame: &Frame,
        cmd: &Command,
        host: &mut impl Adapter,
    ) -> Feedback {
        if frame.screen.app != App::Goldy
            || frame.screen.mode != Mode::Direct
            || host.snapshot().as_ref() != Some(frame)
            || !req.permitted(host.now_ms())
        {
            return self.refuse(policy::STALE, host);
        }
        let Some(field) = frame.screen.unique(Label::Search) else {
            return self.refuse(policy::STALE, host);
        };
        let applied = self.draft.as_mut().is_some_and(|draft| {
            draft.apply(
                &frame.screen,
                cmd,
                self.revision,
                host.now_ms(),
                req.id,
                |identity, expected, value| {
                    host.focused_editor_matches(field, expected)
                        && req.permitted(host.now_ms())
                        && host.perform(
                            &frame.screen,
                            Effect::SetDraft {
                                identity,
                                expected,
                                value,
                            },
                        )
                        && host.focused_editor_matches(field, value)
                },
            )
        });
        if !applied {
            return self.refuse(policy::STALE, host);
        }
        self.feedback(Status::Confirmed, "Draft updated. Nothing sent.")
    }
    fn dispatch(
        &mut self,
        req: &Request<'_>,
        cmd: &Command,
        selection: &Selection,
        frame: &Frame,
        host: &mut impl Adapter,
    ) -> Feedback {
        use Command::*;
        let screen = &frame.screen;
        if screen.mode != Mode::Direct
            || !selection.current(host.now_ms(), screen)
            || (!matches!(cmd, Direct { .. }) && !host.aligned(&selection.target))
            || host.snapshot().as_ref() != Some(frame)
            || !req.permitted(host.now_ms())
            || !selection.current(host.now_ms(), screen)
        {
            return self.refuse(policy::STALE, host);
        }
        let target = &selection.target;
        if (!matches!(cmd, Scroll { .. } | OpenResult) && frame.covered.contains(&target.label))
            || (matches!(cmd, SearchNow) && frame.covered.contains(&Label::Find))
        {
            return self.refuse(policy::MANUAL, host);
        }
        let expected = self.fixture_draft.as_deref();
        let mut draft = None;
        let action = match cmd {
            Activate | Direct { .. } | OpenResult if selection.actionable() => {
                if screen.app == App::Fixture && target.label == Label::Search {
                    draft = Some(String::new());
                }
                Effect::Click(target)
            }
            Edit { text, replace }
                if screen.app == App::Fixture && target.label == Label::Query =>
            {
                let Some(before) = expected.filter(|s| host.focused_editor_matches(target, s))
                else {
                    return self.refuse(policy::STALE, host);
                };
                let value = if *replace || before.is_empty() {
                    text.clone()
                } else {
                    format!("{before} {text}")
                };
                if !safety::safe_draft(&value) {
                    return self.refuse(policy::BLOCKED, host);
                }
                Effect::SetDraft {
                    identity: &target.identity,
                    expected: before,
                    value: draft.insert(value),
                }
            }
            SearchNow if screen.app == App::Fixture && target.label == Label::Query => {
                let Some(before) =
                    expected.filter(|s| !s.is_empty() && host.focused_editor_matches(target, s))
                else {
                    return self.refuse(policy::STALE, host);
                };
                let Some(button) = screen
                    .unique(Label::Find)
                    .filter(|b| screen.clear_target(b))
                else {
                    return self.refuse(policy::STALE, host);
                };
                Effect::Find {
                    editor: target,
                    button,
                    expected: before,
                }
            }
            Scroll { forward } if screen.app != App::Goldy => {
                let Some(list_id) = frame.scroll_id else {
                    return self.refuse(policy::MANUAL, host);
                };
                Effect::Scroll {
                    list_id,
                    forward: *forward,
                }
            }
            _ => return self.refuse(policy::MANUAL, host),
        };
        let started = host.now_ms();
        if !selection.current(started, screen)
            || !req.permitted(started)
            || !host.perform(screen, action)
        {
            return self.refuse(policy::STALE, host);
        }
        self.cancel(host);
        if screen.app == App::Fixture {
            self.pending = Some(Pending {
                evidence: Evidence::new(selection.clone(), cmd.clone(), self.revision, started),
                draft,
                expected: None,
            });
            return self.feedback(Status::Pending, "Checking…");
        }
        if screen.app == App::Goldy
            && target.label == Label::Search
            && host.focused_editor_matches(target, "")
        {
            self.draft = CursorDraft::new(selection.clone(), self.revision, started);
            if self.draft.is_some() {
                return self.feedback(Status::Confirmed, "Search selected. Review before sending.");
            }
        }
        self.feedback(
            Status::Requested,
            "Requested. Check the screen before continuing.",
        )
    }

    /// Called by an event or bounded timer. There is no retry path to `perform`.
    pub fn observe(&mut self, revision: u64, host: &mut impl Adapter) -> Feedback {
        if revision != self.revision || self.stopped || self.pending.is_none() {
            return self.feedback(Status::Ignored, "No matching request.");
        }
        let Some(frame) = host.snapshot().filter(|frame| self.accepts(frame)) else {
            return self.refuse(policy::STALE, host);
        };
        let now = host.now_ms();
        let Some(pending) = &mut self.pending else {
            return self.refuse(policy::STALE, host);
        };
        if !pending.evidence.valid(now, revision) || !pending.evidence.same_window(&frame.screen) {
            return self.refuse("Check the screen. I couldn’t confirm the result.", host);
        }
        let screen = &frame.screen;
        let matches = pending.draft.as_deref().is_some_and(|text| {
            screen
                .unique(Label::Query)
                .is_some_and(|field| host.focused_editor_matches(field, text))
        });
        let observed = pending.evidence.observed(now, revision, screen, matches);
        if let Some(Step::Highlight { selection, message }) = observed {
            if let Some((prior, at)) = &pending.expected
                && prior == screen
            {
                if now.saturating_sub(*at) >= 180 {
                    let draft = pending.draft.take();
                    return self.display(selection, message, draft, Status::Confirmed, host);
                }
            } else {
                pending.expected = Some((screen.clone(), now));
            }
        } else {
            pending.expected = None;
        }
        self.feedback(Status::Pending, "Checking…")
    }
}
