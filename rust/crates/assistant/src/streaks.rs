//! Private, user-entered check-ins. Never reads Snapchat or attempts to share a card.
use crate::{Action, clock::Clock, router::Step, safety::safe_label};
use chrono::NaiveDate;
use serde::{Deserialize, Serialize};
use std::collections::BTreeSet;

const FIRST: u32 = 7_100_000;
const LIMIT: u32 = 7_200_000;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
struct Check {
    date: NaiveDate,
    count: u32,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Entry {
    pub id: u32,
    pub name: String,
    last: Option<Check>,
    previous: Option<Check>,
}

impl Entry {
    pub fn count(&self, today: NaiveDate) -> u32 {
        self.last
            .filter(|c| (0..=1).contains(&(today - c.date).num_days()))
            .map_or(0, |c| c.count)
    }
    pub fn due(&self, today: NaiveDate) -> bool {
        self.last.is_none_or(|c| c.date < today)
    }
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct List {
    next: u32,
    people: Vec<Entry>,
}
impl Default for List {
    fn default() -> Self {
        Self {
            next: FIRST,
            people: vec![],
        }
    }
}
fn clean(text: &str) -> Option<String> {
    if text.chars().count() > 64 || text.chars().any(char::is_control) {
        return None;
    }
    let name = text.split_whitespace().collect::<Vec<_>>().join(" ");
    (safe_label(&name, 28)
        && name.chars().any(char::is_alphabetic)
        && pattern!(r"^[\p{L}\p{M} .’'-]+$").is_match(&name)
        && !name.to_lowercase().contains("www."))
    .then_some(name)
}
impl List {
    pub fn entries(&self) -> &[Entry] {
        &self.people
    }
    pub fn valid(&self) -> bool {
        let mut ids = BTreeSet::new();
        let mut names = BTreeSet::new();
        (FIRST..=LIMIT).contains(&self.next)
            && self.people.len() <= 100
            && self.people.iter().all(|p| {
                (FIRST..self.next).contains(&p.id)
                    && ids.insert(p.id)
                    && names.insert(p.name.to_lowercase())
                    && clean(&p.name).as_ref() == Some(&p.name)
                    && p.last.is_none_or(|c| (1..=1_000_000).contains(&c.count))
                    && p.previous.is_none_or(|c| {
                        (1..=1_000_000).contains(&c.count)
                            && p.last.is_some_and(|last| last.date > c.date)
                    })
            })
    }
    pub(crate) fn handle(
        &mut self,
        raw: &str,
        clock: &Clock,
    ) -> Result<Option<Step>, &'static str> {
        let Some(c) = pattern!(
            r"(?i)^(add streak|mark streak|undo streak|streak status|preview streak card) (.+)$"
        )
        .captures(raw) else {
            return Ok(None);
        };
        let name = clean(&c[2]).ok_or("Use a short nickname without private details.")?;
        let op = c[1].to_lowercase();
        let index = self
            .people
            .iter()
            .position(|person| person.name.to_lowercase() == name.to_lowercase());
        if op == "add streak" {
            if index.is_some() {
                return Err("That nickname is already in your private list.");
            }
            if self.next >= LIMIT || self.people.len() >= 100 {
                return Err("Your private list is full.");
            }
            self.people.push(Entry {
                id: self.next,
                name,
                last: None,
                previous: None,
            });
            self.next += 1;
            return Ok(Some(Step::message("Added to your private list.")));
        }
        let entry = &mut self.people[index.ok_or("Choose a nickname from your private list.")?];
        let today = clock.date();
        match op.as_str() {
            "mark streak" => {
                if !entry.due(today) {
                    return Err("Already checked in.");
                }
                let count = entry.count(today) + 1;
                if count > 1_000_000 {
                    return Err("Check-in limit reached.");
                }
                entry.previous = entry.last;
                entry.last = Some(Check { date: today, count });
            }
            "undo streak" => {
                if entry.last.is_none_or(|c| c.date != today) {
                    return Err("No check-in today to undo.");
                }
                entry.last = entry.previous.take();
            }
            "preview streak card" => {
                if entry.last.is_none_or(|c| c.date != today) {
                    return Err("Check in today before making a card.");
                }
                let text = format!("{} days of check-ins", entry.count(today));
                return Ok(Some(Step::proposal(
                    "Private preview. Nothing shared.",
                    Action::Preview {
                        title: "Check-in card".into(),
                        text,
                    },
                )));
            }
            _ => {}
        }
        Ok(Some(Step::message(format!(
            "{} days of local check-ins.",
            entry.count(today)
        ))))
    }
}
