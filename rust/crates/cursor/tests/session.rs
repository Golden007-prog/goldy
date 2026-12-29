use goldy_cursor::{
    native::{Frame, WindowSafety},
    *,
};
use std::{cell::Cell, collections::VecDeque};

fn on() -> WindowSafety {
    WindowSafety {
        signed_in: true,
        unlocked: true,
        interactive: true,
        active_and_focused: true,
        single_application_window: true,
        public_surface: true,
        personal_profile: true,
        accurate_geometry: true,
        no_call_camera_dictation_or_manual_capture: true,
        no_active_gesture: true,
    }
}

fn home() -> Screen {
    Screen {
        owner: "owner".into(),
        app: App::Goldy,
        mode: Mode::Direct,
        window_id: 7,
        targets: vec![
            Target::new(Label::Search, "field", Rect::new(120, 200, 190, 280)),
            Target::new(Label::Home, "home", Rect::new(20, 200, 100, 280)),
        ],
        viewport: Rect::new(0, 0, 400, 780),
        density: 1.,
        rtl: false,
        display_id: 0,
        rotation: 0,
        content_version: 1,
        result_number: None,
    }
}

struct Host {
    screen: Screen,
    queue: VecDeque<Option<Frame>>,
    now: u64,
    latency: u64,
    approved: bool,
    render: bool,
    tip: Option<Target>,
    focused: bool,
    draft: String,
    reads: usize,
    writes: usize,
    clicks: Vec<String>,
}
impl Default for Host {
    fn default() -> Self {
        Self {
            screen: home(),
            queue: VecDeque::new(),
            now: 1_000,
            latency: 0,
            approved: true,
            render: true,
            tip: None,
            focused: false,
            draft: String::new(),
            reads: 0,
            writes: 0,
            clicks: vec![],
        }
    }
}
impl Adapter for Host {
    fn now_ms(&self) -> u64 {
        self.now
    }
    fn snapshot(&mut self) -> Option<Frame> {
        self.reads += 1;
        self.now += self.latency;
        self.queue
            .pop_front()
            .unwrap_or_else(|| Frame::goldy(self.screen.clone(), on()))
    }
    fn aligned(&self, target: &Target) -> bool {
        self.tip.as_ref() == Some(target)
    }
    fn clear(&mut self) {
        self.tip = None;
    }
    fn draw(&mut self, selection: &Selection, _appearance: Appearance, _message: &str) -> bool {
        if !self.render {
            return false;
        }
        self.tip = Some(selection.target.clone());
        true
    }
    fn drawn_tip(&self) -> Option<(i32, i32)> {
        self.tip.as_ref().map(Target::center)
    }
    fn focused_editor_matches(&self, field: &Target, expected: &str) -> bool {
        self.focused && field.identity == "field" && self.draft == expected
    }
    fn perform(&mut self, _screen: &Screen, effect: Effect<'_>) -> bool {
        match effect {
            Effect::Click(t) => {
                self.clicks.push(t.identity.clone());
                self.focused = self.approved && t.identity == "field";
                self.approved
            }
            Effect::SetDraft {
                identity,
                expected,
                value,
            } if identity == "field" && self.focused && self.approved && self.draft == expected => {
                self.writes += 1;
                self.draft = value.into();
                true
            }
            _ => panic!("unexpected effect"),
        }
    }
}

fn direct(host: &mut Host) -> CursorSession {
    let mut session = CursorSession::new("owner");
    let prefs = Options::default().with(App::Goldy, Mode::Direct);
    assert!(session.configure("owner", prefs, Appearance::default(), host));
    session
}
fn typed<'a>(id: u64, text: &'a str, revision: u64, now: u64) -> Request<'a> {
    Request {
        owner: "owner",
        id,
        revision,
        captured_ms: now,
        text,
        source: Source::Typed,
    }
}
fn try_it(session: &mut CursorSession, host: &mut Host, id: u64, text: &str) -> Feedback {
    let req = typed(id, text, session.revision(), host.now);
    session.execute(req, host)
}

#[test]
fn explicit_consent_and_exact_action_count() {
    let mut h = Host::default();
    let mut session = CursorSession::new("owner");
    assert_eq!(
        try_it(&mut session, &mut h, 1, "show the cursor").status,
        Status::Blocked
    );
    assert!(h.tip.is_none() && h.clicks.is_empty());
    assert_eq!(h.reads, 0);
    let prefs = Options::default().with(App::Goldy, Mode::Guide);
    let appearance = Appearance::default();
    session.configure("owner", prefs, appearance, &mut h);
    h.screen.mode = Mode::Guide;
    assert_eq!(
        try_it(&mut session, &mut h, 2, "Tap Search").status,
        Status::Highlight
    );
    assert_eq!(
        try_it(&mut session, &mut h, 3, "Tap that").status,
        Status::Highlight
    );
    assert!(h.clicks.is_empty());
    session.configure(
        "owner",
        prefs.with(App::Goldy, Mode::Direct),
        appearance,
        &mut h,
    );
    h.screen.mode = Mode::Direct;
    assert_eq!(
        try_it(&mut session, &mut h, 4, "Tap that").status,
        Status::Blocked
    );
    for (id, phrase) in [
        (5, "Point to Search"),
        (6, "a little left"),
        (7, "what does this do?"),
    ] {
        assert_eq!(
            try_it(&mut session, &mut h, id, phrase).status,
            Status::Highlight
        );
        assert!(h.clicks.is_empty());
    }
    assert_eq!(h.tip.as_ref().unwrap().label, Label::Home);
    let stamp = session.revision();
    assert_eq!(
        try_it(&mut session, &mut h, 8, "Tap that").status,
        Status::Requested
    );
    assert_eq!(h.clicks, ["home"]);
    assert_eq!(
        try_it(&mut session, &mut h, 8, "Tap home").status,
        Status::Ignored
    );
    assert_eq!(
        session
            .execute(typed(9, "tap home", stamp, 1000), &mut h)
            .status,
        Status::Ignored
    );
    assert_eq!(
        try_it(&mut session, &mut h, 10, "Tap that").status,
        Status::Blocked
    );
    assert_eq!(h.clicks, ["home"]);
}

#[test]
fn a_second_fresh_read_is_required_for_every_activation() {
    for attack in 0..11 {
        let mut h = Host::default();
        let mut session = direct(&mut h);
        try_it(&mut session, &mut h, 1, "Point to Search");
        let mut altered = h.screen.clone();
        let mut access = on();
        match attack {
            0 => altered.targets[0].identity = "recycled".into(),
            1 => altered.targets[0].bounds.left += 1,
            2 => altered.owner = "guest".into(),
            3 => altered.targets[0].label = Label::TestVoice,
            4 => access.unlocked = false,
            5 => access.public_surface = false,
            6 => access.single_application_window = false,
            7 => access.active_and_focused = false,
            8 => access.no_call_camera_dictation_or_manual_capture = false,
            9 => access.no_active_gesture = false,
            _ => altered.mode = Mode::Off,
        }
        h.queue.push_back(Frame::goldy(h.screen.clone(), on()));
        h.queue.push_back(Frame::goldy(altered, access));
        let answer = try_it(&mut session, &mut h, 2, "Tap that");
        assert_eq!(answer.status, Status::Blocked, "case {attack}");
        assert_eq!(h.reads, 3);
        assert!(h.clicks.is_empty());
        assert!(h.tip.is_none());
    }
}

#[test]
fn voice_authority_can_expire_during_resolution() {
    for fail_at in 1..=4 {
        let mut h = Host::default();
        let mut session = direct(&mut h);
        let calls = Cell::new(0);
        let auth = |account: &str, id: u64| {
            assert_eq!(account, "owner");
            assert_eq!(id, 17);
            calls.set(calls.get() + 1);
            calls.get() < fail_at
        };
        let req = Request {
            source: Source::Voice(&auth),
            ..typed(17, "Tap Home", session.revision(), 1000)
        };
        assert_eq!(session.execute(req, &mut h).status, Status::Blocked);
        assert_eq!(calls.get(), fail_at);
        assert!(h.clicks.is_empty());
    }
    let mut host = Host {
        latency: 4100,
        ..Default::default()
    };
    let mut session = direct(&mut host);
    assert_eq!(
        try_it(&mut session, &mut host, 10, "Tap Home").status,
        Status::Blocked
    );
    assert!(host.clicks.is_empty());
}

#[test]
fn lost_render_alignment_takeover_and_stop_prevent_late_effects() {
    let mut h = Host {
        render: false,
        ..Default::default()
    };
    let mut s = direct(&mut h);
    assert_eq!(
        try_it(&mut s, &mut h, 1, "point to search").status,
        Status::Blocked
    );
    assert!(!s.active(h.now));
    h.render = true;
    try_it(&mut s, &mut h, 2, "point to search");
    h.tip = None;
    assert_eq!(
        try_it(&mut s, &mut h, 3, "tap that").status,
        Status::Blocked
    );
    let first = try_it(&mut s, &mut h, 4, "Show cursor");
    let second = try_it(&mut s, &mut h, 5, "Keep moving right");
    assert!(!s.expire(first.revision, &mut h));
    assert_eq!(
        try_it(&mut s, &mut h, 6, "Freeze").status,
        Status::Highlight
    );
    assert_eq!(
        try_it(&mut s, &mut h, 7, "I’ll take over").status,
        Status::Yielded
    );
    assert_eq!(s.observe(second.revision, &mut h).status, Status::Ignored);
    let last = try_it(&mut s, &mut h, 8, "point to search");
    h.now += LIFETIME_MS;
    assert!(s.expire(last.revision, &mut h));
    assert!(h.tip.is_none());
    assert_eq!(
        try_it(&mut s, &mut h, 9, "Goldy stop").status,
        Status::Stopped
    );
    assert!(!s.configure(
        "owner",
        Options::default().with(App::Goldy, Mode::Direct),
        Appearance::default(),
        &mut h
    ));
    assert_eq!(
        try_it(&mut s, &mut h, 10, "tap search").status,
        Status::Blocked
    );
    assert!(h.clicks.is_empty());
}

#[test]
fn claim_ring_is_bounded_and_a_session_also_tracks_the_high_water_id() {
    let mut ledger = Dispatch::default();
    assert!(!ledger.claim("", 1));
    assert!(ledger.claim("alice", 1));
    assert!(!ledger.claim("alice", 1));
    assert!(ledger.claim("bob", 1));
    let mut h = Host::default();
    let mut s = direct(&mut h);
    for id in 1..=64 {
        try_it(&mut s, &mut h, id, "point to search");
    }
    assert_eq!(
        try_it(&mut s, &mut h, 1, "tap search").status,
        Status::Ignored
    );
    assert_eq!(
        s.execute(
            Request {
                owner: "guest",
                ..typed(65, "tap search", s.revision(), h.now)
            },
            &mut h
        )
        .status,
        Status::Blocked
    );
    assert_eq!(
        try_it(&mut s, &mut h, 66, "tap search").status,
        Status::Blocked
    );
    assert!(h.clicks.is_empty());
}

#[test]
fn verified_home_edits_are_literal_and_undo_is_compare_and_set() {
    let mut h = Host::default();
    let mut s = direct(&mut h);
    assert_eq!(
        try_it(&mut s, &mut h, 1, "tap search").status,
        Status::Confirmed
    );
    for (id, phrase, expected) in [
        (2, "type tap Send", "tap Send"),
        (3, "replace it with plant respiration", "plant respiration"),
        (4, "append explained", "plant respiration explained"),
        (5, "undo my last edit", "plant respiration"),
        (6, "redo", "plant respiration explained"),
    ] {
        assert_eq!(try_it(&mut s, &mut h, id, phrase).status, Status::Confirmed);
        assert_eq!(h.draft, expected);
    }
    h.draft = "my manual edit".into();
    assert_eq!(try_it(&mut s, &mut h, 7, "undo").status, Status::Blocked);
    assert_eq!(h.writes, 5);
    assert_eq!(h.clicks, ["field"]);
    assert_eq!(h.draft, "my manual edit");
    assert!(!s.active(h.now));
}

#[test]
fn home_edits_require_a_clean_focused_field_current_revision_and_ordinary_text() {
    for failure in 0..8 {
        let mut h = Host::default();
        let mut session = direct(&mut h);
        try_it(&mut session, &mut h, 1, "tap search");
        let mut phrase = "type hello";
        match failure {
            0 => h.focused = false,
            1 => h.screen.targets[0].identity = "other".into(),
            2 => h.screen.rotation = 1,
            3 => h.now += LIFETIME_MS,
            4 => phrase = "type १२ ३ ४",
            5 => phrase = "type my banking PIN",
            6 => phrase = "enter",
            _ => phrase = "type 123\u{200b}4",
        }
        assert_eq!(
            try_it(&mut session, &mut h, 2, phrase).status,
            Status::Blocked,
            "{failure}"
        );
        assert_eq!(h.writes, 0);
        assert_eq!(h.clicks, ["field"]);
    }
}

#[test]
fn a_draft_which_loses_a_compare_and_set_cannot_be_reused() {
    let screen = home();
    let sel = Selection::new(&screen, &screen.targets[0], 1);
    let mut draft = CursorDraft::new(sel, 12, 2).unwrap();
    let command = parse("type something", true).unwrap();
    assert!(!draft.apply(&screen, &command, 13, 3, 1, |_, _, _| panic!()));
    assert!(!draft.apply(&screen, &command, 12, 3, 1, |_, _, _| false));
    assert!(!draft.active(4, 12));
    assert!(!draft.apply(&screen, &command, 12, 5, 2, |_, _, _| panic!()));
}
