//! Portable data shared with the platform renderers. No platform handles are retained.
use serde::{Deserialize, Serialize};

pub const LIFETIME_MS: u64 = 15_000;
pub const CONFIRM_MS: u64 = 1_400;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum App {
    Goldy,
    #[serde(rename = "youtube")]
    YouTube,
    Maps,
    Fixture,
}
impl App {
    pub const fn package(self) -> &'static str {
        match self {
            Self::Goldy => "in.goldenskaraoke.sankalp",
            Self::YouTube => "com.google.android.youtube",
            Self::Maps => "com.google.android.apps.maps",
            Self::Fixture => "com.goldy.cursorfixture",
        }
    }

    /// Domain restriction in addition to (not a substitute for) proving the target's identity.
    pub fn supports(self, label: Label) -> bool {
        use Label::*;
        match self {
            Self::Goldy => !matches!(
                label,
                Explore | Library | Saved | Subscriptions | Query | Find | Result | Pointer
            ),
            Self::YouTube => matches!(label, Search | Home | Explore | Library | Subscriptions),
            Self::Maps => matches!(label, Search | Explore | Saved),
            Self::Fixture => matches!(label, Search | Find | Query | Result),
        }
    }
}

macro_rules! labels {
    ($($role:ident => $title:literal $(| $alias:literal)*),* $(,)?) => {
        #[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
        #[serde(rename_all = "snake_case")]
        pub enum Label { $($role),* }
        impl Label {
            pub const fn title(self) -> &'static str {
                match self { $( Self::$role => $title ),* }
            }
            pub fn named(text: &str) -> Option<Self> {
                let lower = text.trim().to_lowercase();
                match lower.as_str() {
                    $( $($alias)|+ => Some(Self::$role), )*
                    _ => None,
                }
            }
        }
    };
}
labels! {
    Search => "Search" | "search" | "search bar" | "ask goldy" | "खोजें" | "खोज" | "सर्च" | "সার্চ" | "খুঁজুন",
    Home => "Home" | "home" | "होम" | "হোম",
    Goals => "Goals" | "goals" | "लक्ष्य" | "গোলস",
    Voice => "Voice" | "voice" | "voice settings" | "वॉइस" | "ভয়েস",
    Language => "Language" | "language" | "languages" | "choose language" | "भाषा" | "ভাষা",
    HandsFree => "Hands-free" | "hands-free" | "hands free",
    MyVoice => "My voice" | "my voice" | "voice setup",
    Tools => "Tools" | "tools",
    Shortcuts => "Shortcuts" | "shortcuts",
    Voices => "Voices" | "voices",
    Coach => "Coach" | "coach" | "goal coach",
    Routines => "Routines" | "routines",
    Theme => "Theme" | "theme" | "change theme" | "थीम" | "থিম",
    Explore => "Explore" | "explore" | "एक्सप्लोर" | "এক্সপ্লোর",
    Library => "Library" | "library" | "लाइब्रेरी" | "লাইব্রেরি",
    Saved => "Saved" | "saved",
    Subscriptions => "Subscriptions" | "subscriptions",
    Alerts => "Important alerts" | "important alerts",
    Streaks => "Snapchat streaks" | "snapchat streaks" | "streak card",
    Apps => "App shortcuts" | "app shortcuts",
    GoalSetup => "Set up a goal with AI" | "set up a goal with ai" | "goal setup",
    TestVoice => "Test my voice" | "test my voice",
    TeachWake => "Set up wake phrase" | "set up wake phrase" | "teach hey goldy",
    Cursor => "Cursor" | "cursor",
    Query => "Search field" | "search field",
    Find => "Find" | "find",
    Result => "Result" | "result",
    Pointer => "Pointer" | "pointer",
}
impl Label {
    pub fn may_tap(self) -> bool {
        !matches!(
            self,
            Self::Pointer | Self::TestVoice | Self::TeachWake | Self::Query | Self::Find
        )
    }
}

macro_rules! preference {
    ($name:ident, $default:ident $(, $extra:ident)*) => {
        #[derive(Debug, Default, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
        #[serde(rename_all = "snake_case")]
        pub enum $name { #[default] $default, $($extra),* }
        impl $name {
            fn from_saved(s: &str) -> Option<Self> {
                match s {
                    stringify!($default) => Some(Self::$default),
                    $(stringify!($extra) => Some(Self::$extra),)*
                    _ => None,
                }
            }
        }
    }
}
preference!(Mode, Off, Guide, Direct);
preference!(Style, Arrow, Dot, Large, Ring);
preference!(Speed, Balanced, Slow, Fast);
preference!(FeedbackMode, Both, Text, Spoken);

impl Speed {
    pub fn duration_ms(self) -> u64 {
        match self {
            Self::Slow => 440,
            Self::Balanced => 240,
            Self::Fast => 130,
        }
    }
}

/// Keep Kotlin's account-scoped wire format. Never grant access on partial decoding.
#[derive(Debug, Default, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Options {
    goldy: Mode,
    youtube: Mode,
    maps: Mode,
    fixture: Mode,
}
impl Options {
    pub fn key(owner: &str) -> String {
        format!("goldy_cursor_v1:{owner}")
    }
    pub fn enabled(self) -> bool {
        self.goldy != Mode::Off
    }
    pub fn mode(self, app: App) -> Mode {
        if !self.enabled() {
            return Mode::Off;
        }
        match app {
            App::Goldy => self.goldy,
            App::YouTube => self.youtube,
            App::Maps => self.maps,
            App::Fixture => self.fixture,
        }
    }
    #[must_use]
    pub fn with(mut self, app: App, mode: Mode) -> Self {
        // Clearing Goldy revokes every app grant. No dormant grants may resurface later.
        if !self.enabled() || (app == App::Goldy && mode == Mode::Off) {
            self = Self::default();
        }
        if app != App::Goldy && !self.enabled() {
            return self;
        }
        match app {
            App::Goldy => self.goldy = mode,
            App::YouTube => self.youtube = mode,
            App::Maps => self.maps = mode,
            App::Fixture => self.fixture = mode,
        }
        self
    }
    pub fn encode(self) -> String {
        if !self.enabled() {
            return String::new();
        }
        format!(
            "{:?},{:?},{:?},{:?}",
            self.goldy, self.youtube, self.maps, self.fixture
        )
    }
    pub fn decode(value: &str) -> Self {
        if value.len() > 32 {
            return Self::default();
        }
        let mut groups = value.split(',').map(Mode::from_saved);
        match (
            groups.next(),
            groups.next(),
            groups.next(),
            groups.next(),
            groups.next(),
        ) {
            (
                Some(Some(goldy)),
                Some(Some(youtube)),
                Some(Some(maps)),
                Some(Some(fixture)),
                None,
            ) if goldy != Mode::Off => Self {
                goldy,
                youtube,
                maps,
                fixture,
            },
            _ => Self::default(),
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default, deny_unknown_fields)]
pub struct Appearance {
    pub style: Style,
    pub speed: Speed,
    pub feedback: FeedbackMode,
    pub contrast: bool,
    pub white_caption: bool,
    pub vibrate: bool,
    pub reduced_motion: bool,
    pub point_first: bool,
    pub bengali: bool,
}
impl Default for Appearance {
    fn default() -> Self {
        Self {
            style: Style::Arrow,
            speed: Speed::Balanced,
            feedback: FeedbackMode::Both,
            contrast: true,
            white_caption: false,
            vibrate: false,
            reduced_motion: false,
            point_first: false,
            bengali: false,
        }
    }
}
impl Appearance {
    pub fn key(owner: &str) -> String {
        format!("cursor_display_v1:{owner}")
    }
    pub fn encode(self) -> String {
        format!(
            "{:?},{:?},{:?},{},{},{},{},{},{}",
            self.style,
            self.speed,
            self.feedback,
            self.contrast,
            self.white_caption,
            self.vibrate,
            self.reduced_motion,
            self.point_first,
            self.bengali
        )
    }
    pub fn decode(value: &str) -> Self {
        fn read(value: &str) -> Option<Appearance> {
            if value.len() > 140 {
                return None;
            }
            let mut groups = value.split(',');
            let prefs = Appearance {
                style: Style::from_saved(groups.next()?)?,
                speed: Speed::from_saved(groups.next()?)?,
                feedback: FeedbackMode::from_saved(groups.next()?)?,
                contrast: groups.next()?.parse().ok()?,
                white_caption: groups.next()?.parse().ok()?,
                vibrate: groups.next()?.parse().ok()?,
                reduced_motion: groups.next()?.parse().ok()?,
                point_first: groups.next()?.parse().ok()?,
                bengali: groups.next()?.parse().ok()?,
            };
            groups.next().is_none().then_some(prefs)
        }
        read(value).unwrap_or_default()
    }
    pub fn duration_ms(self, continuous: bool, system_reduced_motion: bool) -> u64 {
        if self.reduced_motion || system_reduced_motion {
            0
        } else if continuous {
            1400
        } else {
            self.speed.duration_ms()
        }
    }
}
