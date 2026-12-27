//! Local catalogs. Stable order preserves the IDs already stored by Goldy.
//! Only a recognized topic and a compatible purpose produce a resource proposal.
use crate::{Action, safety::normalized};
use serde::Serialize;
use std::{collections::HashMap, sync::LazyLock};

fn rows<const N: usize>(input: &'static str) -> impl Iterator<Item = [&'static str; N]> {
    input.lines().map(|line| {
        line.split('\t')
            .collect::<Vec<_>>()
            .try_into()
            .expect("static catalog row")
    })
}

#[derive(Clone, Copy, Debug, Serialize)]
pub struct Routine {
    pub id: usize,
    pub goal: &'static str,
    pub route: &'static str,
    pub trigger: &'static str,
    pub title: &'static str,
    pub instruction: &'static str,
}

pub fn routines() -> &'static [Routine] {
    static ITEMS: LazyLock<Vec<Routine>> = LazyLock::new(|| {
        rows(include_str!("../data/routines.tsv"))
            .enumerate()
            .map(|(id, [goal, route, trigger, title, instruction])| Routine {
                id,
                goal,
                route,
                trigger,
                title,
                instruction,
            })
            .collect()
    });
    &ITEMS
}

pub fn routine(text: &str) -> Option<&'static Routine> {
    static LOOKUP: LazyLock<HashMap<String, &Routine>> =
        LazyLock::new(|| routines().iter().map(|r| (key(r.trigger), r)).collect());
    LOOKUP.get(&key(text)).copied()
}

#[derive(Clone, Copy, Debug, Serialize)]
pub struct Lesson {
    pub id: &'static str,
    pub track: &'static str,
    pub title: &'static str,
    pub source: &'static str,
    pub duration: &'static str,
    pub url: &'static str,
}
pub fn lessons() -> &'static [Lesson] {
    static ITEMS: LazyLock<Vec<Lesson>> = LazyLock::new(|| {
        rows(include_str!("../data/lessons.tsv"))
            .map(|[id, track, title, source, duration, url]| Lesson {
                id,
                track,
                title,
                source,
                duration,
                url,
            })
            .collect()
    });
    &ITEMS
}

#[derive(Clone, Copy, Debug, Serialize)]
pub struct Language {
    pub category: &'static str,
    pub id: &'static str,
    pub name: &'static str,
    pub native: &'static str,
    pub stt: &'static str,
    pub tts: &'static str,
    pub clone_code: &'static str,
    pub rtl: bool,
}
pub fn languages() -> &'static [Language] {
    static ITEMS: LazyLock<Vec<Language>> = LazyLock::new(|| {
        rows(include_str!("../data/languages.tsv"))
            .map(
                |[category, id, name, native, stt, tts, clone_code, rtl]| Language {
                    category,
                    id,
                    name,
                    native,
                    stt,
                    tts,
                    clone_code,
                    rtl: rtl == "true",
                },
            )
            .collect()
    });
    &ITEMS
}

#[derive(Clone, Debug, Serialize)]
pub struct Voice {
    pub id: &'static str,
    pub name: String,
    pub model: &'static str,
    pub locale: String,
}
fn title(word: &str) -> String {
    let mut chars = word.chars();
    let Some(first) = chars.next() else {
        return String::new();
    };
    format!("{}{}", first.to_uppercase(), chars.as_str())
}
pub fn voices() -> &'static [Voice] {
    static ITEMS: LazyLock<Vec<Voice>> = LazyLock::new(|| {
        rows(include_str!("../data/voices.tsv"))
            .map(|[id, model]| {
                let mut parts = id.split('_');
                let base = title(parts.next().unwrap_or_default());
                let (name, locale) = if model == "cloned" {
                    ("My Cloned Voice".to_owned(), "multi".to_owned())
                } else if let Some(code) = parts.next() {
                    let locale = format!("{code}-IN");
                    let lang = languages()
                        .iter()
                        .find(|l| l.id == locale)
                        .map_or("Hindi", |l| l.name);
                    let style = parts
                        .map(title)
                        .collect::<Vec<_>>()
                        .join(" ")
                        .replace("Kyc", "Verification")
                        .replace("Ecomm", "Shopping")
                        .replace("Edtech", "Study Tutor")
                        .replace("Latenight", "Late Night")
                        .replace("Ads", "Promo")
                        .replace("Bot", "Quick Guide");
                    (format!("{base} · {lang} {style}"), locale)
                } else {
                    (format!("{base} · Studio"), "multi".to_owned())
                };
                Voice {
                    id,
                    model,
                    name,
                    locale,
                }
            })
            .collect()
    });
    &ITEMS
}

#[derive(Clone, Debug, Serialize)]
pub struct App {
    pub name: &'static str,
    pub package: &'static str,
    pub aliases: Vec<&'static str>,
}
pub fn apps() -> &'static [App] {
    static ITEMS: LazyLock<Vec<App>> = LazyLock::new(|| {
        rows(include_str!("../data/apps.tsv"))
            .map(|[name, package, aliases]| App {
                name,
                package,
                aliases: aliases.split('|').collect(),
            })
            .collect()
    });
    &ITEMS
}

/// Ambiguous names are never resolved by substring, iteration order or a model.
pub fn app(name: &str) -> Option<&'static App> {
    static BY_NAME: LazyLock<HashMap<String, Option<&App>>> = LazyLock::new(|| {
        let mut index = HashMap::new();
        for app in apps() {
            for alias in app.aliases.iter().copied().chain([app.name]) {
                index
                    .entry(normalized(alias))
                    .and_modify(|value: &mut Option<&App>| {
                        if value.is_some_and(|old| old.package != app.package) {
                            *value = None;
                        }
                    })
                    .or_insert(Some(app));
            }
        }
        index
    });
    BY_NAME.get(&normalized(name)).copied().flatten()
}

pub(crate) fn canonical(text: &str) -> &str {
    static ALIASES: LazyLock<HashMap<String, &str>> = LazyLock::new(|| {
        rows(include_str!("../data/phrases.tsv"))
            .map(|[alias, command]| (normalized(alias), command))
            .collect()
    });
    ALIASES.get(text).copied().unwrap_or(text)
}

#[derive(Clone, Copy, Debug, Serialize)]
pub struct Topic {
    pub id: usize,
    pub group: &'static str,
    pub subject: &'static str,
    pub name: &'static str,
    pub question: &'static str,
}
pub fn topics() -> &'static [Topic] {
    static ITEMS: LazyLock<Vec<Topic>> = LazyLock::new(|| {
        rows(include_str!("../data/topics.tsv"))
            .enumerate()
            .map(|(id, [group, subject, name, question])| Topic {
                id,
                group,
                subject,
                name,
                question,
            })
            .collect()
    });
    &ITEMS
}
fn key(raw: &str) -> String {
    normalized(raw)
        .trim_end_matches(['.', '!', '?', '।'])
        .replace('\'', "")
}

struct SearchEntry {
    name: String,
    full: String,
}
static INDEX: LazyLock<Vec<SearchEntry>> = LazyLock::new(|| {
    topics()
        .iter()
        .map(|t| SearchEntry {
            name: key(t.name),
            full: key(&format!("{} {} {}", t.name, t.subject, t.group)),
        })
        .collect()
});

pub fn search_topics(query: &str) -> Vec<&'static Topic> {
    if query.chars().count() > 90 {
        return vec![];
    }
    let needle = key(query);
    let terms: Vec<_> = needle.split_whitespace().collect();
    let mut first = Vec::new();
    let mut other = Vec::new();
    for (topic, item) in topics().iter().zip(INDEX.iter()) {
        if item.name.starts_with(&needle) {
            first.push(topic)
        } else if terms.iter().all(|word| item.full.contains(word)) {
            other.push(topic)
        }
    }
    first.extend(other);
    first
}

#[derive(Clone, Copy, Debug, Serialize)]
pub struct Purpose {
    pub id: &'static str,
    pub label: &'static str,
    pub spoken: &'static str,
    pub provider: &'static str,
    fit: &'static str,
    suffix: &'static str,
}
pub fn purposes() -> &'static [Purpose] {
    static ITEMS: LazyLock<Vec<Purpose>> = LazyLock::new(|| {
        rows(include_str!("../data/purposes.tsv"))
            .map(|[id, label, spoken, fit, suffix, provider]| Purpose {
                id,
                label,
                spoken,
                fit,
                suffix,
                provider,
            })
            .collect()
    });
    &ITEMS
}

impl Purpose {
    pub fn supports(&self, topic: &Topic) -> bool {
        let subject = topic.subject;
        let group = topic.group;
        let academic = matches!(group, "maths" | "science" | "society" | "words");
        match self.fit {
            "Any" => true,
            "Academic" => academic,
            "Practical" => !academic,
            "Visual" => {
                matches!(group, "science" | "arts")
                    || matches!(
                        subject,
                        "Geometry"
                            | "Indian geography"
                            | "World geography"
                            | "Indian history"
                            | "World history"
                            | "Gardening"
                            | "Kitchen skills"
                    )
            }
            "Problems" => {
                group == "maths"
                    || matches!(
                        subject,
                        "Motion and forces" | "Light and energy" | "Python" | "Computer science"
                    )
            }
            "Research" => {
                matches!(group, "science" | "society")
                    || matches!(
                        subject,
                        "Literature"
                            | "Computer science"
                            | "Data and AI"
                            | "Data and chance"
                            | "Learning habits"
                    )
            }
            "Place" => {
                matches!(subject, "Indian geography" | "World geography")
                    && !matches!(
                        topic.name,
                        "Coastal plains of India"
                            | "Black soil in India"
                            | "Indian agriculture"
                            | "Tea cultivation in India"
                            | "Indian forests"
                            | "Indian national parks"
                            | "Indian climate"
                            | "Himalayan glaciers"
                            | "Mediterranean climate"
                            | "Latitude and longitude"
                            | "Time zones"
                            | "Map projections"
                            | "Topographic maps"
                            | "Population density"
                            | "Deltas and estuaries"
                            | "Tropical grasslands"
                            | "Tundra"
                            | "Rain shadows"
                            | "Urban geography"
                    )
            }
            "News" => matches!(
                subject,
                "Earth and climate" | "Space" | "Civics" | "Economics and society" | "Data and AI"
            ),
            "Coding" => matches!(
                subject,
                "Python" | "Web design" | "Computer science" | "Data and AI"
            ),
            "Stories" => matches!(
                subject,
                "Indian history"
                    | "World history"
                    | "Civics"
                    | "Economics and society"
                    | "Literature"
                    | "Music fundamentals"
            ),
            "Crafts" => matches!(
                subject,
                "Crafts" | "Drawing and painting" | "Gardening" | "Kitchen skills"
            ),
            "Tech" => group == "tech",
            _ => false,
        }
    }
}

/// The host can display the prepared text. Nothing is opened, sent, or placed on the clipboard.
pub fn study(topic_id: usize, purpose_id: &str) -> Option<Action> {
    let topic = topics().get(topic_id)?;
    let purpose = purposes()
        .iter()
        .find(|p| p.id == purpose_id && p.supports(topic))?;
    let name = topic.name;
    let q = topic.question;
    let text = match purpose.id {
        "note" => format!(
            "{name}\n\nWhat I know so far\n\n{q}\n\nOne useful example\n\nWhat I want to check next"
        ),
        "test" => format!(
            "{name}\n\nCover your notes and answer from memory.\n{q}\n\nMy answer\n\nWhat I changed after checking"
        ),
        "example" => format!("Could you share a clear example of {name}?\n{q}"),
        "feedback" => {
            format!("Could you review my explanation of {name}? Which part needs more evidence?")
        }
        "invite" => {
            format!("Would you like to study {name} together? We could each bring an example.")
        }
        "challenge" => format!("Group challenge for {name}\n{q} Let’s compare our approaches."),
        "advice" => format!("Which beginner-friendly book or video on {name} helped you most?"),
        "event" => format!("Learn · {name}"),
        _ => {
            return Some(Action::Search {
                provider: purpose.provider.into(),
                query: format!("{name} {}", purpose.suffix).trim_end().into(),
            });
        }
    };
    Some(Action::Preview {
        title: format!("{} · {name}", purpose.label),
        text,
    })
}

pub(crate) fn study_command(text: &str) -> Option<Action> {
    if text.len() > 380 {
        return None;
    }
    let (prefix, name) = if let Some(t) = text.strip_prefix("study ") {
        ("", t)
    } else {
        text.split_once(" on ")?
    };
    let name = key(name);
    let id = INDEX.iter().position(|e| e.name == name)?;
    if prefix.is_empty() {
        let topic = topics().get(id)?;
        return Some(Action::Preview {
            title: topic.name.into(),
            text: topic.question.into(),
        });
    }
    let purpose = purposes().iter().find(|p| p.spoken == prefix)?;
    study(id, purpose.id)
}

#[derive(Clone, Copy, Debug, Serialize)]
pub struct CoachTool {
    pub title: &'static str,
    pub phrase: &'static str,
    pub hint: &'static str,
    pub lesson: &'static str,
}
pub fn coach_tools() -> &'static [CoachTool] {
    static ITEMS: LazyLock<Vec<CoachTool>> = LazyLock::new(|| {
        rows(include_str!("../data/coach.tsv"))
            .map(|[title, phrase, hint, lesson]| CoachTool {
                title,
                phrase,
                hint,
                lesson,
            })
            .collect()
    });
    &ITEMS
}

#[derive(Clone, Debug, Serialize)]
pub struct WeekStyle {
    pub title: &'static str,
    pub phrase: &'static str,
    pub intent: &'static str,
    pub prepare: &'static str,
    pub checkpoint: &'static str,
    pub minutes: u8,
    pub days: Vec<u8>,
}
pub fn week_styles() -> &'static [WeekStyle] {
    static ITEMS: LazyLock<Vec<WeekStyle>> = LazyLock::new(|| {
        rows(include_str!("../data/styles.tsv"))
            .map(
                |[title, phrase, intent, prepare, checkpoint, mins, days]| WeekStyle {
                    title,
                    phrase,
                    intent,
                    prepare,
                    checkpoint,
                    minutes: mins.parse().unwrap(),
                    days: days.split(',').map(|day| day.parse().unwrap()).collect(),
                },
            )
            .collect()
    });
    &ITEMS
}

/// English prompts and twelve checked-in translations used by the offline emergency card.
#[derive(Debug, Serialize)]
pub struct Phrasebook {
    pub locale: &'static str,
    pub phrases: [&'static str; 5],
}

pub fn phrasebooks() -> &'static [Phrasebook] {
    static ITEMS: LazyLock<Vec<Phrasebook>> = LazyLock::new(|| {
        rows(include_str!("../data/travel.tsv"))
            .map(|[locale, a, b, c, d, e]| Phrasebook {
                locale,
                phrases: [a, b, c, d, e],
            })
            .collect()
    });
    &ITEMS
}

pub fn travel_phrase(source: &str, locale: &str) -> Option<&'static str> {
    let normalize = |s: &str| {
        normalized(s.trim_matches(|c: char| c.is_whitespace() || "?.!।،؟۔\"'“”‘’".contains(c)))
    };
    let q = normalize(source);
    let target = if locale == "or-IN" { "od-IN" } else { locale };
    let id = phrasebooks()
        .iter()
        .find_map(|r| r.phrases.iter().position(|phrase| normalize(phrase) == q))?;
    Some(phrasebooks().iter().find(|r| r.locale == target)?.phrases[id])
}
