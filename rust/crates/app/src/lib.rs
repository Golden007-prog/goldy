//! Rust-native front end shared by Android NativeActivity and Linux desktop.
use eframe::egui::{self, Align, Button, Color32, RichText, Stroke, Vec2, pos2, vec2};
use goldy_core::{
    Goldy,
    assistant::catalog,
    cursor::{self, Label, Lesson, Mode, Selection},
};
use std::{
    path::PathBuf,
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

#[cfg(target_os = "android")]
mod account_device;
#[cfg(target_os = "android")]
mod connected;
#[cfg(target_os = "android")]
mod editor;
mod fonts;
mod library;
#[cfg(any(target_os = "android", test))]
mod login;
#[cfg(target_os = "android")]
mod mic;
#[cfg(all(test, not(target_os = "android")))]
#[path = "test_mic.rs"]
mod mic;
#[cfg(any(test, target_os = "android"))]
mod question;
#[cfg(any(test, target_os = "android"))]
use question::Question;
mod storage;
#[cfg(any(test, target_os = "android"))]
mod studio;
mod tasks;
const TASKS: usize = 10;
const PHRASES: usize = 9;
const STUDY: usize = 6;
const WORKSHOP: usize = 7;
const PROGRESS: usize = 8;
const HOME: usize = 0;
const GOALS: usize = 1;
const VOICE: usize = 2;
const PRACTICE: usize = 3;
const SETTINGS: usize = 4;
const DRAFTS: usize = 5;
const OWNER: &str = "local";
const QUICK: [&str; 4] = [
    "What time is it?",
    "Log 1 glass of water",
    "Read 10 pages",
    "20 km in miles",
];

pub fn launch(options: eframe::NativeOptions, directory: Option<PathBuf>) -> eframe::Result<()> {
    eframe::run_native(
        "Goldy",
        options,
        Box::new(move |cc| {
            fonts::load(&cc.egui_ctx);
            Ok(Box::new(Client::new(directory)))
        }),
    )
}

#[cfg(target_os = "android")]
#[unsafe(no_mangle)]
pub fn android_main(app: android_activity::AndroidApp) {
    let directory = app.internal_data_path();
    let options = eframe::NativeOptions {
        android_app: Some(app.clone()),
        ..Default::default()
    };
    let _ = eframe::run_native(
        "Goldy",
        options,
        Box::new(move |cc| {
            fonts::load(&cc.egui_ctx);
            Ok(Box::new(connected::AndroidHost::new(app, directory)))
        }),
    );
}

#[derive(Clone, Copy, PartialEq)]
enum Field {
    Query,
    Filter,
    Draft,
}
impl Field {
    fn limit(self) -> usize {
        match self {
            Self::Query => 2048,
            Self::Filter => 256,
            Self::Draft => 1024,
        }
    }
}
struct Client {
    #[cfg(target_os = "android")]
    login_caption: Option<String>,
    #[cfg(target_os = "android")]
    account_requested: bool,
    #[cfg(target_os = "android")]
    editor: Option<editor::Editor>,
    #[cfg(any(test, target_os = "android"))]
    studio: Option<studio::Studio>,
    session: Goldy,
    #[cfg(any(test, target_os = "android"))]
    question: Question,
    page: usize,
    since: Instant,
    query: String,
    message: String,
    filter: String,
    activity: usize,
    travel: usize,
    lesson: Lesson,
    tasks: tasks::Explorer,
    workshop: cursor::workshop::Workshop,
    mode: Mode,
    selection: Option<Selection>,
    targets: Vec<cursor::Target>,
    draft: String,
    directory: Option<PathBuf>,
    clock_override: Option<i32>,
}

fn unix_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as i64
}

impl Client {
    fn new(directory: Option<PathBuf>) -> Self {
        Self::for_owner(directory, OWNER)
    }
    fn for_owner(directory: Option<PathBuf>, owner: &str) -> Self {
        let (mut session, clock_override) = directory
            .as_deref()
            .and_then(|path| storage::load_for(path, owner))
            .unwrap_or_else(|| (Goldy::new(owner).expect("stable local identity"), None));
        let mode = if session.account.cursor.enabled {
            Mode::Guide
        } else {
            Mode::Off
        };
        session.account.assistant.settings.listening = false;
        let draft = session.account.drafts.text().to_string();
        Self {
            #[cfg(any(test, target_os = "android"))]
            studio: None,
            #[cfg(target_os = "android")]
            login_caption: None,
            #[cfg(target_os = "android")]
            account_requested: false,
            #[cfg(target_os = "android")]
            editor: None,
            session,
            #[cfg(any(test, target_os = "android"))]
            question: Question::Idle,
            page: HOME,
            since: Instant::now(),
            query: String::new(),
            message: String::new(),
            filter: String::new(),
            activity: 0,
            travel: 1,
            lesson: Lesson::default(),
            tasks: tasks::Explorer::default(),
            workshop: cursor::workshop::Workshop::new(cursor::workshop::Topic::Message),
            mode,
            selection: None,
            targets: Vec::new(),
            draft,
            directory,
            clock_override,
        }
    }
    fn now(&self) -> u64 {
        self.since.elapsed().as_millis() as u64
    }
    fn change_page(&mut self, page: usize) {
        #[cfg(any(test, target_os = "android"))]
        {
            self.question = Question::Idle;
        }
        #[cfg(target_os = "android")]
        if let Some(editor) = self.editor.as_mut() {
            editor.cancel();
        }
        #[cfg(any(test, target_os = "android"))]
        if let Some(studio) = self.studio.as_mut() {
            studio.cancel();
        }
        self.selection = None;
        self.filter.clear();
        self.query.clear();
        self.message.clear();
        if page != PRACTICE {
            self.session.leave_practice();
            self.lesson = Lesson::default()
        }
        if self.page == TASKS || page == TASKS {
            self.tasks = tasks::Explorer::default();
        }
        self.page = page;
    }
    fn stop(&mut self) {
        self.session.stop();
        self.change_page(HOME);
        self.message = "Stopped. Your saved progress is unchanged.".into();
    }
    fn save(&self) -> Result<(), &'static str> {
        let dir = self
            .directory
            .as_ref()
            .ok_or("Storage is off. Choose a private data directory at launch.")?;
        storage::save(dir, &self.session, self.clock_override)
    }
    fn offset_at(&self, now_ms: i64) -> Option<i32> {
        storage::resolve_offset(self.clock_override, now_ms, |time| {
            #[cfg(target_os = "android")]
            {
                self.studio.as_ref()?.device_offset(time)
            }
            #[cfg(not(target_os = "android"))]
            {
                let _ = time;
                Some(0)
            }
        })
    }
    fn field_text(&mut self, field: Field) -> &mut String {
        match field {
            Field::Query => &mut self.query,
            Field::Filter => &mut self.filter,
            Field::Draft => &mut self.draft,
        }
    }
    #[cfg(any(target_os = "android", test))]
    fn accept_edit(&mut self, field: Field, value: Option<String>) {
        self.selection = None;
        if let Some(text) = value.filter(|s| {
            s.chars().count() <= field.limit()
                && !s.contains('\0')
                && (field == Field::Draft || !s.contains(['\n', '\r']))
        }) {
            *self.field_text(field) = text;
        } else {
            self.message = "Couldn’t edit this field. Try again.".to_string();
        }
    }
    #[cfg(target_os = "android")]
    fn open_editor(&mut self, field: Field, ctx: &egui::Context) {
        self.selection = None;
        if let Some(studio) = self.studio.as_mut() {
            studio.cancel();
        }
        let draft = self.field_text(field).clone();
        if let Some(editor) = self.editor.as_mut() {
            editor.open(field, draft, ctx);
        }
    }
    fn input_field(
        &mut self,
        ui: &mut egui::Ui,
        field: Field,
        hint: &str,
        width: f32,
    ) -> egui::Response {
        #[cfg(target_os = "android")]
        {
            let value = self.field_text(field);
            let label = if value.is_empty() {
                hint
            } else {
                value.as_str()
            };
            let height = if field == Field::Draft { 144. } else { 50. };
            let button = egui::Button::new(label).truncate();
            let response = ui.add_sized([width, height], button);
            if response.clicked() {
                self.open_editor(field, ui.ctx());
            }
            response
        }
        #[cfg(not(target_os = "android"))]
        {
            let value = self.field_text(field);
            if field == Field::Draft {
                return ui.add(
                    egui::TextEdit::multiline(value)
                        .char_limit(field.limit())
                        .desired_rows(6)
                        .desired_width(width),
                );
            }
            let mut edit = egui::TextEdit::singleline(value)
                .margin(egui::Margin::symmetric(12, 14))
                .char_limit(field.limit())
                .hint_text(hint);
            if field == Field::Query {
                edit = edit.vertical_align(Align::Center).id(egui::Id::new("ask"));
            }
            ui.add_sized([width, 50.], edit)
        }
    }
    fn register(&mut self, label: Label, response: &egui::Response) {
        let rect = response.rect;
        if rect.is_positive() {
            self.targets.push(cursor::Target::new(
                label,
                format!("target-{:?}", label),
                cursor::Rect::new(
                    rect.left().ceil() as i32,
                    rect.top().ceil() as i32,
                    rect.right().floor() as i32,
                    rect.bottom().floor() as i32,
                ),
            ));
        }
    }
    fn screen(&self, full: egui::Rect) -> cursor::Screen {
        cursor::Screen {
            owner: self.session.owner().into(),
            app: cursor::App::Goldy,
            mode: self.mode,
            window_id: 1,
            targets: self.targets.clone(),
            viewport: cursor::Rect::new(0, 0, full.max.x.ceil() as i32, full.max.y.ceil() as i32),
            density: 1.,
            rotation: 0,
            display_id: 0,
            rtl: false,
            content_version: self.page as u64,
            result_number: None,
        }
    }
    fn submit(&mut self, text: &str, ctx: &egui::Context) {
        #[cfg(any(test, target_os = "android"))]
        {
            self.question = Question::Idle;
        }
        // Task commands are confined to the in-memory practice screen.
        if self.page == TASKS {
            self.submit_task(text);
            return;
        }
        if text.trim().is_empty() {
            return;
        }
        match goldy_core::policy::decision(text) {
            "stop" => {
                self.stop();
                return;
            }
            "allow" => (),
            _ => {
                self.selection = None;
                self.message = goldy_core::policy::MANUAL.into();
                return;
            }
        }
        if self.page == HOME
            && let Some(id) = goldy_core::exercises::destination(text)
        {
            self.change_page(TASKS);
            if id != 0 {
                self.tasks.begin(id);
            }
            return;
        }
        if self.page == PRACTICE
            && self.lesson.paused
            && !text.eq_ignore_ascii_case("resume")
            && !text.eq_ignore_ascii_case("start over")
        {
            self.message = "Choose Resume to continue the lesson.".into();
            return;
        }
        if self.page == WORKSHOP {
            self.workshop.request(text);
            return;
        }
        if self.page == PRACTICE {
            self.lesson = self.session.practice(text, self.now());
            return;
        }
        if let Some(command) = cursor::parse(text, self.selection.is_some()) {
            if self.mode == Mode::Off {
                self.message = "Open Voice and enable Cursor first.".into();
                return;
            }
            let screen = self.screen(ctx.screen_rect());
            let step = cursor::resolve(
                &command,
                self.selection.as_ref(),
                &screen,
                self.now(),
                &Default::default(),
            );
            self.selection = None;
            match step {
                cursor::Step::Highlight { selection, message } => {
                    self.message = if message.is_empty() {
                        format!("Pointing to {}.", selection.target.label.title())
                    } else {
                        message
                    };
                    self.selection = Some(selection);
                    ctx.request_repaint_after(Duration::from_secs(15));
                }
                cursor::Step::End { message } => self.message = message,
                cursor::Step::Activate { selection }
                    if self.mode == Mode::Direct && selection.current(self.now(), &screen) =>
                {
                    match selection.target.label {
                        Label::Home => self.change_page(HOME),
                        Label::Goals => self.change_page(GOALS),
                        Label::Voice => self.change_page(VOICE),
                        Label::Search => {
                            #[cfg(target_os = "android")]
                            self.open_editor(Field::Query, ctx);
                            #[cfg(not(target_os = "android"))]
                            ctx.memory_mut(|memory| memory.request_focus(egui::Id::new("ask")))
                        }
                        _ => self.message = "Please finish that step yourself.".into(),
                    }
                }
                _ => self.message = "Please finish that step yourself.".into(),
            }
            return;
        }
        self.selection = None;
        let now = unix_ms();
        let Some(offset) = self.offset_at(now) else {
            self.message =
                "I couldn’t read the device time zone. Choose an offset in Settings.".into();
            return;
        };
        let result = self.session.typed(text, now, offset);
        if result.kind == "intent"
            && let Some(action) = result.proposals.as_array().and_then(|items| items.first())
        {
            match action["kind"].as_str() {
                Some("navigate") => match action["route"].as_str().unwrap_or("") {
                    "home" | "goldy" => self.change_page(HOME),
                    "voice" | "voice:setup" | "voice:access" | "voice:cursor" => {
                        self.change_page(VOICE)
                    }
                    "goals" | "sheet:coach" | "sheet:routines" | "sheet:week"
                    | "sheet:goal_setup" => self.change_page(GOALS),
                    "sheet:discover" | "sheet:study_week" => self.change_page(STUDY),
                    "sheet:lang" => self.change_page(SETTINGS),
                    "sheet:phrases" | "sheet:travel" => self.change_page(PHRASES),
                    s if s.starts_with("life:") || s == "family" || s == "post" => {
                        self.change_page(GOALS);
                        if let Some(item) = catalog::routines().iter().find(|r| r.route == s) {
                            self.activity = item.id;
                            self.filter = item.goal.to_owned();
                        }
                    }
                    _ => (),
                },
                Some("preview") => {
                    if let Some(text) = action["text"].as_str() {
                        self.draft = text.into();
                        self.change_page(DRAFTS);
                    }
                }
                _ => {
                    self.message="This step needs the Android assistant. Nothing was opened, dialed or sent.".into();
                    return;
                }
            }
        }
        self.message = if result.kind == "unhandled" {
            #[cfg(any(test, target_os = "android"))]
            {
                self.question = Question::offer(text, self.session.owner(), self.page);
                if matches!(self.question, Question::Offer(_)) {
                    self.message.clear();
                    return;
                }
            }
            "Try a local calculation, goal or reminder.".into()
        } else {
            result.text
        };
    }

    fn tip(&mut self, ctx: &egui::Context) {
        let Some(selection) = self.selection.as_ref() else {
            return;
        };
        if !selection.current(self.now(), &self.screen(ctx.screen_rect())) {
            self.selection = None;
            return;
        }
        let (x, y) = selection.target.center();
        let pt = pos2(x as f32, y as f32);
        let painter = ctx.layer_painter(egui::LayerId::new(
            egui::Order::Foreground,
            "pointer".into(),
        ));
        let radius = if self.session.account.cursor.large {
            14.
        } else {
            8.
        };
        painter.circle_filled(pt, radius + 2., Color32::BLACK);
        painter.circle_filled(pt, radius, Color32::WHITE);
        painter.circle_filled(pt, radius * 0.48, Color32::BLACK);
    }

    fn home(&mut self, ui: &mut egui::Ui) {
        let ink = ui.visuals().text_color();
        let diameter = ui.available_width().min(180.);
        let (rect, _) = ui.allocate_exact_size(
            vec2(ui.available_width(), diameter + 22.),
            egui::Sense::hover(),
        );
        let center = rect.center();
        for n in 0..60 {
            let axis = egui::Vec2::angled(std::f32::consts::TAU * n as f32 / 60.);
            let length = if n % 5 == 0 { 11. } else { 5. };
            ui.painter().line_segment(
                [
                    center + axis * (diameter / 2. - length),
                    center + axis * (diameter / 2.),
                ],
                Stroke::new(1.3, ink),
            );
        }
        ui.painter().circle_filled(center, diameter * 0.32, ink);
        for i in -6i32..=6 {
            let dx = i as f32 * 6.;
            let h = 6. + 11. * (i as f32 * 0.9).cos().abs();
            ui.painter().line_segment(
                [center + vec2(dx, -h), center + vec2(dx, h)],
                Stroke::new(2.4, ui.visuals().panel_fill),
            );
        }
        ui.vertical_centered(|ui| {
            ui.label(RichText::new("How can I help?").size(25.).strong());
            ui.label("Local answers on this device");
        });
        ui.add_space(18.);
        for cmd in QUICK {
            if row(ui, cmd).clicked() {
                self.submit(cmd, ui.ctx());
            }
        }
    }

    fn goals(&mut self, ui: &mut egui::Ui) {
        ui.heading("My goals");
        ui.horizontal(|ui| {
            if ui.button("My progress").clicked() {
                self.change_page(PROGRESS);
            }
            if ui.button("Study library").clicked() {
                self.change_page(STUDY);
            }
        });
        ui.label("Choose a routine for a small next step.");
        ui.add_space(10.);
        self.input_field(ui, Field::Filter, "Search routines", ui.available_width());
        ui.add_space(10.);
        let needle = self.filter.to_lowercase();
        let all = catalog::routines();
        if let Some(pick) = all.get(self.activity) {
            ui.label(RichText::new(pick.title).size(20.).strong());
            ui.label(pick.instruction);
            if row(ui, "Preview a week").clicked() {
                self.submit(
                    &format!("make a small start plan to {}", pick.trigger),
                    ui.ctx(),
                );
            }
            if row(ui, "Keep as a draft").clicked() {
                self.draft = pick.instruction.into();
                self.change_page(DRAFTS);
            }
        }
        ui.add_space(12.);
        let mut last = "";
        for item in all {
            if !needle.is_empty()
                && !format!("{} {}", item.goal, item.title)
                    .to_lowercase()
                    .contains(&needle)
            {
                continue;
            }
            if item.goal != last {
                last = item.goal;
                ui.add_space(12.);
                ui.heading(item.goal);
            }
            if ui
                .add_sized(
                    [ui.available_width(), 48.],
                    Button::new(item.title).selected(self.activity == item.id),
                )
                .clicked()
            {
                self.activity = item.id;
                ui.scroll_to_rect(
                    egui::Rect::from_min_size(ui.min_rect().min, Vec2::splat(1.)),
                    Some(Align::TOP),
                );
            }
        }
    }
    fn voice(&mut self, ui: &mut egui::Ui) {
        ui.heading("Goldy Cursor");
        ui.label(
            "Guide points to controls. Direct can activate a selected safe control inside Goldy.",
        );
        if row(ui, "Start practice").clicked() {
            self.change_page(PRACTICE);
        }
        ui.horizontal_wrapped(|ui| {
            for (option, name) in [
                (Mode::Off, "Off"),
                (Mode::Guide, "Guide"),
                (Mode::Direct, "Direct"),
            ] {
                if ui
                    .add(
                        Button::new(name)
                            .min_size(vec2(70., 48.))
                            .selected(self.mode == option),
                    )
                    .clicked()
                {
                    self.mode = option;
                    self.session.account.cursor.enabled = option != Mode::Off;
                    self.selection = None;
                }
            }
        });
        ui.checkbox(&mut self.session.account.cursor.large, "Larger pointer");
        ui.add_space(16.);
        ui.heading("My voice");
        #[cfg(any(test, target_os = "android"))]
        if let Some(studio) = self.studio.as_mut() {
            studio.ui(ui);
        }
        #[cfg(not(any(test,target_os="android")))]
        ui.label("Use Goldy on Android for a private microphone check. This desktop session does not record audio.");
        ui.add_space(16.);
        if row(ui, "Travel phrases").clicked() {
            self.change_page(PHRASES);
        }
        if row(ui, "Language and display").clicked() {
            self.change_page(SETTINGS);
        }
        if row(ui, "Drafts").clicked() {
            self.change_page(DRAFTS);
        }
    }

    fn practice(&mut self, ui: &mut egui::Ui) {
        ui.horizontal_wrapped(|ui| {
            ui.heading("Cursor practice");
            if ui.button("Explore tasks").clicked() {
                self.change_page(TASKS);
            }
        });
        if self.page != PRACTICE {
            return;
        }
        ui.label("Only sample items change. Nothing is sent.");
        ui.add_space(10.);
        for (i, target) in [
            cursor::PracticeTarget::Library,
            cursor::PracticeTarget::Notes,
        ]
        .iter()
        .enumerate()
        {
            let prefix = if self.lesson.choosing {
                format!("{}  ", i + 1)
            } else {
                String::new()
            };
            let name = if i == 0 { "Library" } else { "Notes" };
            let active = self.lesson.target.as_ref() == Some(target);
            let button = Button::new(format!("{prefix}{name}    ·    Search")).selected(active);
            let width = ui.available_width();
            let inset = (width * 0.18).min(64.);
            let choice = ui
                .horizontal(|ui| {
                    if i == 1 {
                        ui.add_space(inset);
                    }
                    ui.add_sized([(width - inset).max(48.), 50.], button)
                })
                .inner;
            if active {
                ui.painter().circle_filled(
                    choice.rect.left_center() + vec2(20., 0.),
                    6.,
                    ui.visuals().text_color(),
                );
            }
            if choice.clicked() {
                let pick = if self.lesson.choosing {
                    if i == 0 { "first" } else { "second" }
                } else {
                    "point to search"
                };
                self.submit(pick, ui.ctx());
            }
        }
        if self.lesson.target == Some(cursor::PracticeTarget::Center) {
            let (r, _) =
                ui.allocate_exact_size(vec2(ui.available_width(), 28.), egui::Sense::hover());
            ui.painter()
                .circle_stroke(r.center(), 7., Stroke::new(2., ui.visuals().text_color()));
        }
        ui.add_space(10.);
        ui.label("Unsent draft");
        ui.label(
            RichText::new(if self.lesson.draft.is_empty() {
                "—"
            } else {
                &self.lesson.draft
            })
            .size(18.)
            .strong(),
        );
        ui.separator();
        for (i, result) in self.lesson.visible.iter().enumerate() {
            let key = if i == 0 {
                cursor::PracticeTarget::FirstResult
            } else {
                cursor::PracticeTarget::SecondResult
            };
            ui.label(
                RichText::new(result)
                    .size(16.)
                    .color(if self.lesson.target == Some(key) {
                        ui.visuals().strong_text_color()
                    } else {
                        ui.visuals().weak_text_color()
                    }),
            );
        }
        ui.add_space(14.);
        ui.label(RichText::new(&self.lesson.feedback).strong());
        if row(ui, &format!("Try “{}”", self.lesson.next)).clicked() {
            self.submit(&self.lesson.next.clone(), ui.ctx());
        }
        if row(ui, "More exercises").clicked() {
            self.change_page(WORKSHOP);
        }
        if row(ui, "Start over").clicked() {
            self.submit("start over", ui.ctx());
        }
    }

    fn settings(&mut self, ui: &mut egui::Ui) {
        #[cfg(target_os = "android")]
        if let Some(email) = self.login_caption.as_deref() {
            ui.heading("Account");
            let guest = email.is_empty();
            ui.label(if guest { "Using Goldy offline" } else { email });
            if row(
                ui,
                if guest {
                    "Continue with Google"
                } else {
                    "Sign out on this phone"
                },
            )
            .clicked()
            {
                self.account_requested = true;
            }
            ui.add_space(12.);
        }
        ui.heading("Display and language");
        let settings = &mut self.session.account.assistant.settings;
        ui.checkbox(&mut settings.dark_mode, "Dark theme");
        let mut automatic = self.clock_override.is_none();
        let label = if cfg!(target_os = "android") {
            "Use device time zone"
        } else {
            "Use UTC"
        };
        if ui.checkbox(&mut automatic, label).changed() {
            self.clock_override = (!automatic).then(|| self.offset_at(unix_ms()).unwrap_or(0));
        }
        if let Some(minutes) = self.clock_override.as_mut() {
            ui.add(
                egui::Slider::new(minutes, storage::OFFSET_RANGE)
                    .step_by(15.)
                    .text("minutes from UTC"),
            );
        }
        if row(ui, "Save on this device").clicked() {
            self.message = match self.save() {
                Ok(()) => "Saved on this device.".into(),
                Err(s) => s.into(),
            };
        }
        ui.add_space(12.);
        ui.label("Search languages");
        self.input_field(ui, Field::Filter, "Search languages", ui.available_width());
        let query = self.filter.to_lowercase();
        for lang in catalog::languages() {
            if !lang.name.to_lowercase().contains(&query) && !lang.native.contains(&query) {
                continue;
            }
            let settings = &mut self.session.account.assistant.settings;
            if ui
                .add_sized(
                    [ui.available_width(), 48.],
                    Button::new(lang.name).selected(settings.language == lang.id),
                )
                .clicked()
            {
                settings.language = lang.id.into();
                self.message = lang.name.into();
            }
        }
    }

    fn drafts(&mut self, ui: &mut egui::Ui) {
        ui.heading("Your draft");
        ui.label("Review and edit locally. Nothing is posted.");
        self.input_field(ui, Field::Draft, "Edit draft", ui.available_width());
        if self.session.account.assistant.life.preview.is_some()
            && row(ui, "Save the original plan to My goals").clicked()
        {
            self.submit("save my week", ui.ctx());
        }
        let docs = &mut self.session.account.drafts;
        if row(ui, "Keep draft").clicked() {
            let old = docs.text().to_owned();
            self.message = if docs.replace(&old, &self.draft) {
                "Draft kept in this session."
            } else {
                "Remove private codes before saving."
            }
            .into()
        }
        ui.horizontal(|ui| {
            if ui.button("Undo").clicked() && docs.undo() {
                self.draft = docs.text().into();
            }
            if ui.button("Redo").clicked() && docs.redo() {
                self.draft = docs.text().into();
            }
        });
    }

    fn render(&mut self, ctx: &egui::Context) {
        #[cfg(target_os = "android")]
        if let Some((field, result)) = self.editor.as_mut().and_then(|e| e.poll(ctx)) {
            self.accept_edit(field, result);
        }
        #[cfg(any(test, target_os = "android"))]
        if let Some(studio) = self.studio.as_mut() {
            studio.tick(ctx);
        }
        let dark = self.session.account.assistant.settings.dark_mode;
        let (background, ink, soft) = if dark {
            (
                Color32::from_rgb(5, 5, 5),
                Color32::from_gray(250),
                Color32::from_rgb(24, 24, 27),
            )
        } else {
            (
                Color32::from_gray(250),
                Color32::from_rgb(9, 9, 11),
                Color32::from_rgb(241, 241, 244),
            )
        };
        let mut theme = if dark {
            egui::Visuals::dark()
        } else {
            egui::Visuals::light()
        };
        theme.panel_fill = background;
        theme.override_text_color = Some(ink);
        theme.widgets.inactive.bg_fill = soft;
        theme.widgets.inactive.weak_bg_fill = soft;
        theme.selection.bg_fill = if dark {
            Color32::from_gray(68)
        } else {
            Color32::from_gray(205)
        };
        theme.selection.stroke.color = ink;
        theme.extreme_bg_color = soft;
        ctx.set_visuals(theme);
        ctx.style_mut(|s| {
            s.spacing.item_spacing = vec2(8., 8.);
            s.spacing.interact_size.y = 48.;
            s.text_styles
                .insert(egui::TextStyle::Body, egui::FontId::proportional(16.));
            s.text_styles
                .insert(egui::TextStyle::Button, egui::FontId::proportional(16.));
        });
        self.targets.clear();
        if ctx.input(|i| !i.focused || i.key_pressed(egui::Key::Escape)) {
            self.selection = None;
            #[cfg(any(test, target_os = "android"))]
            {
                self.question = Question::Idle;
            }
        }
        egui::TopBottomPanel::top("top")
            .show_separator_line(false)
            .show(ctx, |ui| {
                ui.add_space(if cfg!(target_os = "android") { 28. } else { 6. });
                ui.horizontal(|ui| {
                    ui.add_space(8.);
                    ui.label(RichText::new("Goldy").size(25.).strong());
                    ui.with_layout(egui::Layout::right_to_left(Align::Center), |ui| {
                        if ui.add_sized([70., 48.], Button::new("Stop")).clicked() {
                            self.stop();
                        }
                        if ui.button("Settings").clicked() {
                            self.change_page(SETTINGS)
                        }
                    });
                });
            });
        egui::TopBottomPanel::bottom("bottom")
            .exact_height(if cfg!(target_os = "android") {
                162.
            } else {
                140.
            })
            .show_separator_line(false)
            .show(ctx, |ui| {
                let mut send = false;
                ui.add_space(8.);
                ui.horizontal(|ui| {
                    let width = (ui.available_width() - 80.).max(64.);
                    let (hint, action) = match self.page {
                        TASKS if !self.tasks.playing() => ("Search tasks or #ID", "Find"),
                        TASKS | PRACTICE => ("Practice command", "Try"),
                        _ => ("Ask Goldy", "Ask"),
                    };
                    let ask = self.input_field(ui, Field::Query, hint, width);
                    self.register(Label::Search, &ask);
                    send = ui.add_sized([68., 50.], Button::new(action)).clicked()
                        || (!cfg!(target_os = "android")
                            && ask.lost_focus()
                            && ui.input(|i| i.key_pressed(egui::Key::Enter)));
                });
                ui.horizontal(|ui| {
                    let width = (ui.available_width() - 16.) / 3.;
                    for (page, label) in [
                        (HOME, Label::Home),
                        (GOALS, Label::Goals),
                        (VOICE, Label::Voice),
                    ] {
                        let response = ui.add_sized(
                            [width, 50.],
                            Button::new(label.title()).selected(self.page == page),
                        );
                        self.register(label, &response);
                        if response.clicked() {
                            self.change_page(page);
                        }
                    }
                });
                if send {
                    let text = std::mem::take(&mut self.query);
                    self.submit(&text, ctx);
                }
                ui.add_space(if cfg!(target_os = "android") {
                    32.
                } else {
                    10.
                });
            });
        egui::CentralPanel::default()
            .frame(egui::Frame::new().inner_margin(16).fill(background))
            .show(ctx, |ui| {
                let mut area = egui::ScrollArea::vertical().id_salt(self.page);
                if self.page == TASKS && self.tasks.take_scroll_reset() {
                    area = area.vertical_scroll_offset(0.);
                }
                area.show(ui, |ui| {
                    #[cfg(any(test, target_os = "android"))]
                    self.question_ui(ui);
                    if !self.message.is_empty() {
                        egui::Frame::new()
                            .fill(soft)
                            .inner_margin(16)
                            .corner_radius(16)
                            .show(ui, |ui| {
                                ui.label(RichText::new(&self.message).size(17.));
                            });
                        ui.add_space(12.);
                    }
                    match self.page {
                        HOME => self.home(ui),
                        GOALS => self.goals(ui),
                        VOICE => self.voice(ui),
                        PRACTICE => self.practice(ui),
                        TASKS => self.explore(ui),
                        SETTINGS => self.settings(ui),
                        DRAFTS => self.drafts(ui),
                        STUDY => self.library(ui),
                        WORKSHOP => self.workshop(ui),
                        PROGRESS => self.progress(ui),
                        PHRASES => self.phrasebook(ui),
                        _ => self.stop(),
                    }
                });
            });
        self.tip(ctx);
    }
}

fn row(ui: &mut egui::Ui, text: &str) -> egui::Response {
    ui.add_sized(
        [ui.available_width(), 48.],
        Button::new(text).corner_radius(14),
    )
}
impl eframe::App for Client {
    fn update(&mut self, ctx: &egui::Context, _: &mut eframe::Frame) {
        self.render(ctx)
    }
}

#[cfg(test)]
mod tests;

#[cfg(test)]
mod snapshots;
