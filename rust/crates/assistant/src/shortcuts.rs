//! User-reviewable shortcut plans. No implicit launch, receiver address, clipboard access,
//! automatic route start, permission grant or submit operation.
use crate::{Safety, Session, clock::Clock, preflight, redact_otp, sensitive_label};
use chrono::{Days, NaiveDate};
use serde::Serialize;
use std::{fmt::Write, sync::LazyLock};

#[derive(Debug, Serialize)]
pub struct Shortcut {
    pub id: &'static str,
    pub group: &'static str,
    pub title: &'static str,
    pub app: &'static str,
    pub form: &'static str,
    pub hint: &'static str,
    pub package: Option<&'static str>,
    #[serde(skip)]
    search: String,
}
impl Shortcut {
    pub fn public_link(&self) -> bool {
        matches!(self.form, "Search" | "Section" | "Directions")
    }
}
pub fn directory() -> &'static [Shortcut] {
    static ITEMS: LazyLock<Vec<Shortcut>> = LazyLock::new(|| {
        include_str!("../data/shortcuts.tsv")
            .lines()
            .map(|line| {
                let [id, group, title, app, form, terms, hint, package] = line
                    .split('\t')
                    .collect::<Vec<_>>()
                    .try_into()
                    .expect("static shortcut");
                Shortcut {
                    id,
                    group,
                    title,
                    app,
                    form,
                    hint,
                    package: (package != "-").then_some(package),
                    search: format!("{app} {title} {group} {terms}").to_lowercase(),
                }
            })
            .collect()
    });
    &ITEMS
}

pub fn search(raw: &str, android: bool, group: Option<&str>) -> Vec<&'static Shortcut> {
    if raw.chars().count() > 90 {
        return vec![];
    }
    let text = raw.to_lowercase();
    let terms: Vec<_> = text.split_whitespace().collect();
    let mut selected: Vec<_> = directory()
        .iter()
        .filter(|entry| {
            (android || entry.public_link())
                && group.is_none_or(|g| g.eq_ignore_ascii_case(entry.group))
                && terms.iter().all(|s| entry.search.contains(s))
        })
        .collect();
    let pinned = [
        "WhatsApp",
        "Directions",
        "Event",
        "Library",
        "YouTube",
        "Captions",
    ];
    selected.sort_by_key(|s| {
        pinned
            .iter()
            .position(|id| *id == s.id)
            .unwrap_or(pinned.len())
    });
    selected
}

#[derive(Clone, Copy, Debug, Default)]
pub enum Travel {
    #[default]
    Transit,
    Walking,
    Driving,
    Motorcycle,
    Bicycle,
}
impl Travel {
    fn mode(self) -> &'static str {
        match self {
            Self::Transit => "transit",
            Self::Walking => "walking",
            Self::Driving => "driving",
            Self::Motorcycle => "two-wheeler",
            Self::Bicycle => "bicycling",
        }
    }
}

#[derive(Default)]
pub struct Input<'a> {
    pub text: &'a str,
    pub secondary: &'a str,
    pub travel: Travel,
    pub day: Option<NaiveDate>,
    pub start: Option<&'a str>,
    pub duration: Option<u16>,
}

/// No Debug or Deserialize implementation. Private drafts must stay out of logs and remote commands.
#[derive(Serialize)]
pub struct Plan {
    pub shortcut: &'static Shortcut,
    pub text: String,
    pub extra: String,
    pub url: Option<String>,
    pub start_ms: Option<i64>,
    pub end_ms: Option<i64>,
}

pub fn safe(input: &str, limit: usize) -> bool {
    let plain = input.replace('\n', " ");
    !input.trim().is_empty() && input.encode_utf16().count()<=limit && input.chars().any(char::is_alphabetic)
        && !pattern!(r"(?i)(?:[\p{Cc}\p{Cf}<>{}@\\]|://|www\.|__\w+__|\b(?:tel|file|content|mailto|intent|data|javascript):|\b(?:my name is|i live at|my email|home address|contact number|private key|personal id|pan card|aadhar|aadhaar|passport|card number|verification code|passcode|goldy stop|hey goldy|मेरा नाम|আমার নাম)\b)").is_match(&plain)
        && !pattern!(r"(?:\p{Nd}[ .()\-–—]*){4}").is_match(&plain)
        && !sensitive_label(&plain) && redact_otp(&plain)==plain && preflight(&plain)==Safety::Allow
}

fn encode(input: &str) -> String {
    let mut result = String::with_capacity(input.len());
    for b in input.bytes() {
        if b.is_ascii_alphanumeric() || b"-_.~".contains(&b) {
            result.push(char::from(b));
        } else {
            write!(&mut result, "%{b:02X}").expect("string formatting");
        }
    }
    result
}

/// Only fixed providers may contribute an origin, path or query key. All user text is percent-encoded.
fn link(id: &str, text: &str, extra: &str, travel: Travel) -> Option<String> {
    let q = encode(text);
    let result = match id {
        "Directions" => format!(
            "https://www.google.com/maps/dir/?api=1&destination={q}&travelmode={}{}",
            travel.mode(),
            if extra.is_empty() {
                String::new()
            } else {
                format!("&origin={}", encode(extra))
            }
        ),
        "Places" => format!("https://www.google.com/maps/search/?api=1&query={q}"),
        "Forecast" => format!("https://www.google.com/search?q=weather%20{q}"),
        "Library" => format!("https://openlibrary.org/search?q={q}"),
        "Scholar" => format!("https://scholar.google.com/scholar?q={q}"),
        "Wikipedia" => format!("https://en.wikipedia.org/wiki/Special:Search?search={q}"),
        "Dictionary" => format!("https://en.wiktionary.org/wiki/Special:Search?search={q}"),
        "Commons" => {
            format!("https://commons.wikimedia.org/wiki/Special:MediaSearch?type=image&search={q}")
        }
        "Books" => format!("https://books.google.com/books?q={q}"),
        "News" => format!("https://news.google.com/search?q={q}&hl=en-IN&gl=IN&ceid=IN%3Aen"),
        "YouTube" => format!("https://www.youtube.com/results?search_query={q}"),
        "Music" => format!("https://music.youtube.com/search?q={q}"),
        "Spotify" => format!("https://open.spotify.com/search/{q}"),
        "SoundCloud" => format!("https://soundcloud.com/search/sounds?q={q}"),
        "Later" => "https://www.youtube.com/playlist?list=WL".into(),
        "Play" => format!("https://play.google.com/store/search?q={q}&c=apps"),
        _ => return None,
    };
    (result.len() <= 2048).then_some(result)
}

pub fn prepare(id: &str, input: Input<'_>, session: &Session) -> Option<Plan> {
    if session.account.trim().is_empty() {
        return None;
    }
    let shortcut = directory().iter().find(|entry| entry.id == id)?;
    let text = input.text.trim();
    let extra = input.secondary.trim();
    match shortcut.form {
        "Section" | "Agenda" | "Settings" => {
            if !input.text.is_empty() {
                return None;
            }
        }
        form => {
            let limit = match form {
                "Message" | "Note" | "Mail" => 480,
                "Event" => 90,
                _ => 100,
            };
            if !safe(input.text, limit) {
                return None;
            }
        }
    }
    if !extra.is_empty()
        && (!matches!(shortcut.form, "Mail" | "Directions")
            || !safe(input.secondary, 90)
            || input.secondary.contains('\n')
            || (id == "Directions" && text.to_lowercase() == extra.to_lowercase()))
    {
        return None;
    }
    let url = if shortcut.public_link() {
        if input.text.contains('\n') || input.secondary.contains('\n') {
            return None;
        }
        Some(link(id, text, extra, input.travel)?)
    } else {
        None
    };
    let mut plan = Plan {
        shortcut,
        text: text.into(),
        extra: extra.into(),
        url,
        start_ms: None,
        end_ms: None,
    };
    if matches!(shortcut.form, "Event" | "Agenda") {
        let clock = Clock::new(session)?;
        let day = input.day?;
        if day < clock.date() || day > clock.date().checked_add_days(Days::new(6))? {
            return None;
        }
        let duration = input.duration.unwrap_or(30);
        let time = if id == "Agenda" {
            720
        } else {
            let value = input.start?;
            if !matches!(duration, 15 | 30 | 45 | 60 | 90 | 120)
                || !pattern!(r"^(?:[01][0-9]|2[0-3]):[0-5][0-9]$").is_match(value)
            {
                return None;
            }
            crate::clock::minute(value)?
        };
        let start = clock.instant(day, time)?;
        if id == "Event" && start <= session.now_ms {
            return None;
        }
        plan.start_ms = Some(start);
        plan.end_ms = Some(start.checked_add(i64::from(duration) * 60_000)?);
    }
    Some(plan)
}
