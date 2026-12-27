//! Account-local activity ledger. All mutations are applied to a scratch copy by the router.
use crate::{
    catalog,
    clock::Clock,
    goals::Week,
    math,
    safety::{digits, safe_label},
};
use chrono::{Datelike, Days, NaiveDate, Timelike};
use serde::{Deserialize, Serialize};
use std::collections::BTreeSet;

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Book {
    pub title: String,
    pub page: u32,
    pub total: u32,
}
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Task {
    pub title: String,
    pub done: bool,
}
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Event {
    pub title: String,
    pub date: NaiveDate,
}
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Offer {
    pub item: String,
    pub price: u32,
}
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Draft {
    pub text: String,
    pub date: Option<NaiveDate>,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default, deny_unknown_fields)]
pub struct LifeState {
    pub date: Option<NaiveDate>,
    pub glasses: u8,
    pub saved_inr: u32,
    pub monthly_goal: u32,
    pub offers: Vec<Offer>,
    pub books: Vec<Book>,
    pub pages_today: u32,
    pub reading_goal: u16,
    pub tasks: Vec<Task>,
    pub focus_minutes: u16,
    pub focus_seconds: u8,
    pub focus_duration: u16,
    pub focus_remaining: u16,
    pub focus_started_ms: Option<i64>,
    pub lessons: BTreeSet<String>,
    pub skill_track: String,
    pub events: Vec<Event>,
    pub split_index: u8,
    pub workout_minutes: u16,
    pub workout_days: u8,
    pub completed_this_week: u8,
    pub missed_this_week: u8,
    pub gym_done_today: bool,
    pub gym_missed_today: bool,
    pub active_days: u8,
    pub last_active: Option<NaiveDate>,
    pub streak: u32,
    pub check_ins: crate::streaks::List,
    pub family_drafts: Vec<Draft>,
    pub posts: Vec<Draft>,
    pub weeks: Vec<Week>,
    pub coach: Option<crate::coach::Coach>,
    /// Generated review state only. It never schedules alerts or changes targets.
    pub preview: Option<Week>,
}

impl Default for LifeState {
    fn default() -> Self {
        Self {
            date: None,
            glasses: 0,
            saved_inr: 0,
            monthly_goal: 5000,
            offers: vec![],
            books: vec![],
            pages_today: 0,
            reading_goal: 10,
            tasks: vec![],
            focus_minutes: 0,
            focus_seconds: 0,
            focus_duration: 25,
            focus_remaining: 25 * 60,
            focus_started_ms: None,
            lessons: BTreeSet::new(),
            skill_track: String::new(),
            events: vec![],
            split_index: 0,
            workout_minutes: 35,
            workout_days: 4,
            completed_this_week: 0,
            missed_this_week: 0,
            gym_done_today: false,
            gym_missed_today: false,
            active_days: 0,
            last_active: None,
            streak: 0,
            check_ins: Default::default(),
            family_drafts: vec![],
            posts: vec![],
            weeks: vec![],
            coach: None,
            preview: None,
        }
    }
}

const WORKOUTS: [&str; 5] = [
    "Full Body Strength & Mobility",
    "Upper Body Push & Core",
    "Lower Body Power & Agility",
    "Back, Arms & Posture",
    "Active Recovery, Walk & Stretch",
];

impl LifeState {
    pub fn valid(&self) -> bool {
        self.coach.is_none_or(|c| c.valid())
            && self.check_ins.valid()
            && self.glasses <= 20
            && self.saved_inr <= i32::MAX as u32
            && (1..=i32::MAX as u32).contains(&self.monthly_goal)
            && self.pages_today <= 100_000
            && (1..=500).contains(&self.reading_goal)
            && self.books.len() <= 100
            && self.books.iter().all(|book| {
                safe_label(&book.title, 100)
                    && book.page <= 10_000_000
                    && book.total <= 10_000_000
                    && (book.total == 0 || book.page <= book.total)
            })
            && self.tasks.len() <= 100
            && self.tasks.iter().all(|task| safe_label(&task.title, 120))
            && self.offers.len() <= 50
            && self
                .offers
                .iter()
                .all(|offer| safe_label(&offer.item, 100) && offer.price > 0)
            && (1..=180).contains(&self.focus_duration)
            && self.focus_remaining <= self.focus_duration * 60
            && self.focus_minutes <= 1440
            && self.focus_seconds < 60
            && self.focus_started_ms.is_none_or(|n| n >= 0)
            && self.active_days <= 7
            && self.completed_this_week <= 7
            && self.missed_this_week <= 7
            && self.completed_this_week + self.missed_this_week <= 7
            && !(self.gym_done_today && self.gym_missed_today)
            && (!self.gym_missed_today || self.missed_this_week > 0)
            && (!self.gym_done_today || self.completed_this_week > 0)
            && (self.split_index as usize) < WORKOUTS.len()
            && (5..=180).contains(&self.workout_minutes)
            && (1..=7).contains(&self.workout_days)
            && self.events.len() <= 64
            && self
                .events
                .iter()
                .all(|event| safe_label(&event.title, 100))
            && self
                .lessons
                .iter()
                .all(|id| catalog::lessons().iter().any(|lesson| lesson.id == id))
            && (self.skill_track.is_empty()
                || catalog::lessons()
                    .iter()
                    .any(|lesson| lesson.track == self.skill_track))
            && self.posts.len() <= 30
            && self.family_drafts.len() <= 30
            && self
                .posts
                .iter()
                .chain(&self.family_drafts)
                .all(|d| safe_label(&d.text, 280))
            && self.weeks.len() <= 7
            && self
                .weeks
                .iter()
                .chain(self.preview.iter())
                .all(Week::valid)
            && self
                .weeks
                .iter()
                .enumerate()
                .all(|(i, w)| self.weeks[..i].iter().all(|p| p.area != w.area))
    }
    /// r01–r08 retain the existing mobile order. Progress is calculated, never supplied by a model.
    pub fn progress(&self) -> [u8; 8] {
        fn percent(value: u64, target: u64) -> u8 {
            (100 * value)
                .checked_div(target)
                .unwrap_or_default()
                .min(100) as u8
        }
        [
            percent(self.pages_today.into(), self.reading_goal.into()),
            percent(self.completed_this_week.into(), self.workout_days.into()),
            percent(self.saved_inr.into(), self.monthly_goal.into()),
            percent(self.lessons.len() as u64, catalog::lessons().len() as u64),
            percent(
                self.tasks.iter().filter(|t| t.done).count() as u64,
                self.tasks.len() as u64,
            ),
            percent(self.glasses.into(), 8),
            percent(self.focus_minutes.into(), self.focus_duration.into()),
            percent(self.active_days.into(), 7),
        ]
    }
    pub(crate) fn refresh(&mut self, clock: &Clock) {
        let date = clock.date();
        let changed = self.date != Some(date);
        if changed {
            if self
                .date
                .is_none_or(|day| day.iso_week() != date.iso_week())
            {
                self.completed_this_week = 0;
                self.missed_this_week = 0;
                self.active_days = 0;
            }
            if self
                .date
                .is_none_or(|day| day.year() != date.year() || day.month() != date.month())
            {
                self.saved_inr = 0;
            }
            self.glasses = 0;
            self.pages_today = 0;
            self.focus_minutes = 0;
            self.focus_seconds = 0;
            self.gym_done_today = false;
            self.gym_missed_today = false;
            if self.last_active != date.pred_opt() {
                self.streak = 0;
            }
            self.date = Some(date);
        }
        let Some(started) = self.focus_started_ms else {
            return;
        };
        let now = clock.utc.timestamp_millis();
        if now < started {
            self.focus_started_ms = None;
            return;
        }
        let seconds = (now - started) / 1000;
        let completed = seconds.min(i64::from(self.focus_remaining));
        self.focus_remaining -= completed as u16;
        self.focus_started_ms = (self.focus_remaining > 0).then_some(started + completed * 1000);
        // A timer may have finished before midnight while the app was closed.
        let today = if changed {
            let since_midnight = i64::from(clock.local.time().num_seconds_from_midnight());
            (completed - (seconds - since_midnight).max(0)).max(0)
        } else {
            completed
        };
        let total =
            (i64::from(self.focus_minutes) * 60 + i64::from(self.focus_seconds) + today).min(86400);
        self.focus_minutes = (total / 60) as u16;
        self.focus_seconds = (total % 60) as u8;
        if today > 0 {
            self.record();
        }
    }

    fn record(&mut self) {
        if self.date != self.last_active {
            self.last_active = self.date;
            self.streak = self.streak.saturating_add(1);
            self.active_days = (self.active_days + 1).min(7);
        }
    }

    pub fn next_workouts(&self) -> Vec<NaiveDate> {
        let Some(date) = self.date else { return vec![] };
        let free = |d: &NaiveDate| !self.events.iter().any(|e| e.date == *d);
        let start = u64::from(self.gym_done_today || self.gym_missed_today);
        let boundary = 7 - u64::from(date.weekday().num_days_from_monday());
        let open: Vec<_> = (start..boundary)
            .filter_map(|d| date.checked_add_days(Days::new(d)))
            .filter(free)
            .collect();
        let count = open.len().min(
            self.workout_days
                .saturating_sub(self.completed_this_week)
                .into(),
        );
        if count == 0 {
            return (boundary..boundary + 7)
                .filter_map(|d| date.checked_add_days(Days::new(d)))
                .filter(free)
                .take(1)
                .collect();
        }
        (0..count)
            .map(|i| open[i * (open.len() - 1) / (count - 1).max(1)])
            .collect()
    }
    fn next_workout(&self) -> String {
        match self.next_workouts().first() {
            Some(day) => format!(
                "Next workout · {day} · {} · {} min.",
                WORKOUTS[self.split_index as usize], self.workout_minutes
            ),
            None => "No free day in the next week. Check your calendar.".into(),
        }
    }
    fn exercise(&mut self, done: bool) -> Result<String, &'static str> {
        if self.gym_done_today {
            return Err("Today’s workout is already logged.");
        }
        if !done {
            if !self.gym_missed_today {
                self.missed_this_week += 1;
                self.gym_missed_today = true;
            }
            return Ok(self.next_workout());
        }
        self.split_index = (self.split_index + 1) % WORKOUTS.len() as u8;
        self.completed_this_week += 1;
        if self.gym_missed_today {
            self.missed_this_week -= 1;
        }
        self.gym_missed_today = false;
        self.gym_done_today = true;
        self.record();
        Ok(format!(
            "Workout logged. {} this week.",
            self.completed_this_week
        ))
    }
    fn book(&self) -> Option<usize> {
        self.books
            .iter()
            .position(|b| b.total == 0 || b.page < b.total)
    }
    fn read(&mut self, n: u32) -> Result<String, &'static str> {
        if !(1..=10_000).contains(&n) || self.pages_today + n > 100_000 {
            return Err("Check the page count.");
        }
        let index = if let Some(i) = self.book() {
            i
        } else {
            if self.books.len() >= 100 {
                return Err("Your shelf is full.");
            }
            self.books.push(Book {
                title: "Reading log".into(),
                page: 0,
                total: 0,
            });
            self.books.len() - 1
        };
        let book = &mut self.books[index];
        let remaining = if book.total == 0 {
            10_000_000
        } else {
            book.total
        } - book.page;
        let added = n.min(remaining);
        if added == 0 {
            return Err("You’ve finished this book.");
        }
        book.page += added;
        self.pages_today += added;
        self.record();
        Ok(format!(
            "Logged {added} {}. {} today.",
            if added == 1 { "page" } else { "pages" },
            self.pages_today
        ))
    }
    fn water(&mut self, increment: i16, locale: &str) -> Result<String, &'static str> {
        let count = i16::from(self.glasses) + increment;
        if !(0..=20).contains(&count) {
            return Err("The daily counter goes from 0 to 20 glasses.");
        }
        self.glasses = count as u8;
        if increment > 0 {
            self.record();
        }
        Ok(match locale.split('-').next().unwrap_or("") {
            "hi" => format!("आज {count} गिलास पानी, लक्ष्य 8।"),
            "bn" => format!("আজ {count} গ্লাস জল। লক্ষ্য 8 গ্লাস।"),
            "ta" => format!("இன்று {count} குவளை தண்ணீர். இலக்கு 8."),
            "te" => format!("ఈరోజు {count} గ్లాసుల నీరు. లక్ష్యం 8."),
            "mr" => format!("आज {count} ग्लास पाणी. ध्येय 8."),
            "gu" => format!("આજે {count} ગ્લાસ પાણી. લક્ષ્ય 8."),
            "kn" => format!("ಇಂದು {count} ಲೋಟ ನೀರು. ಗುರಿ 8."),
            "ml" => format!("ഇന്ന് {count} ഗ്ലാസ് വെള്ളം. ലക്ഷ്യം 8."),
            "pa" => format!("ਅੱਜ {count} ਗਲਾਸ ਪਾਣੀ। ਟੀਚਾ 8।"),
            "od" | "or" => format!("ଆଜି {count} ଗ୍ଲାସ ପାଣି। ଲକ୍ଷ୍ୟ 8।"),
            "ur" => format!("آج پانی کے {count} گلاس۔ ہدف 8۔"),
            _ => format!("{count} of 8 glasses today."),
        })
    }
    fn focus(&mut self, minutes: Option<u16>, now: i64) -> Result<String, &'static str> {
        if self.focus_started_ms.is_some() {
            return Err("Your focus timer is already running.");
        }
        let duration = minutes.unwrap_or(self.focus_duration);
        if !(1..=180).contains(&duration) {
            return Err("Choose 1 to 180 minutes.");
        }
        self.focus_duration = duration;
        if minutes.is_some() || self.focus_remaining == 0 {
            self.focus_remaining = duration * 60;
        }
        self.focus_started_ms = Some(now);
        Ok(format!(
            "Focus started. {} minutes left.",
            self.focus_remaining.div_ceil(60)
        ))
    }
    fn add_task(&mut self, title: &str) -> Result<String, &'static str> {
        if !safe_label(title, 120) {
            return Err("Use a short task name without private codes.");
        }
        if self.tasks.len() >= 100 {
            return Err("Remove a task before adding another.");
        }
        if self
            .tasks
            .iter()
            .any(|t| !t.done && t.title.to_lowercase() == title.to_lowercase())
        {
            return Err("That task is already on your list.");
        }
        self.tasks.insert(
            0,
            Task {
                title: title.to_owned(),
                done: false,
            },
        );
        Ok("Added to your focus list.".into())
    }
    fn save_draft(
        &mut self,
        text: &str,
        post: bool,
        date: Option<NaiveDate>,
    ) -> Result<String, &'static str> {
        let drafts = if post {
            &mut self.posts
        } else {
            &mut self.family_drafts
        };
        if !safe_label(text, 280) {
            return Err("Use a short draft without private codes.");
        }
        if drafts.len() >= 30 {
            return Err("Your draft list is full.");
        }
        if drafts.iter().any(|d| d.date == date && d.text == text) {
            return Err("That draft is already saved.");
        }
        drafts.insert(
            0,
            Draft {
                text: text.into(),
                date,
            },
        );
        self.record();
        Ok("Saved a local draft. Nothing sent or published.".into())
    }
    fn list_drafts(&self, post: bool) -> String {
        let drafts = if post {
            &self.posts
        } else {
            &self.family_drafts
        };
        if drafts.is_empty() {
            return "No saved drafts here yet.".into();
        }
        format!(
            "{} local drafts. Open {} to review.",
            drafts.len(),
            if post { "Post" } else { "Family" }
        )
    }
}

pub(crate) fn execute(
    state: &mut LifeState,
    raw: &str,
    q: &str,
    clock: &Clock,
    locale: &str,
) -> Result<Option<String>, &'static str> {
    if raw.chars().count() > 512 {
        return Ok(None);
    }
    let q = digits(q);
    let q = q.as_str();
    let message = match q {
        "drank water"
        | "i drank water"
        | "log water"
        | "paani piya"
        | "pani piya"
        | "पानी पिया"
        | "জল খেলাম"
        | "தண்ணீர் குடித்தேன்"
        | "నీళ్లు తాగాను"
        | "पाणी प्यायलो"
        | "પાણી પીધું"
        | "ನೀರು ಕುಡಿದೆ"
        | "വെള്ളം കുടിച്ചു"
        | "ਪਾਣੀ ਪੀਤਾ"
        | "ପାଣି ପିଇଲି"
        | "پانی پیا" => state.water(1, locale)?,
        "undo water" | "remove one glass" => state.water(-1, locale)?,
        "how much water today"
        | "how much water did i drink today"
        | "aaj kitna pani"
        | "आज कितना पानी" => state.water(0, locale)?,
        "how much have i saved"
        | "how much have i saved this month"
        | "kitna bachaya"
        | "कितना बचाया" => {
            format!("You’ve saved ₹{} this month.", state.saved_inr)
        }
        "log reading" => state.read(10)?,
        "how many pages today" | "reading progress" => format!(
            "{} of {} pages today.",
            state.pages_today, state.reading_goal
        ),
        "where did i stop reading" | "resume reading" | "current book" => {
            let Some(index) = state.book() else {
                return Err("Choose a book from your shelf.");
            };
            let book = &state.books[index];
            format!("{} · next page {}.", book.title, book.page + 1)
        }
        "start focus" | "resume focus" | "start focus timer" => {
            state.focus(None, clock.utc.timestamp_millis())?
        }
        "pause focus" | "pause focus timer" => {
            if state.focus_started_ms.take().is_none() {
                return Err("No focus timer is running.");
            }
            format!(
                "Paused. {} minutes left.",
                state.focus_remaining.div_ceil(60)
            )
        }
        "how long have i focused" | "how long have i focused today" | "focus status" => format!(
            "You focused for {} minutes and {} seconds today.",
            state.focus_minutes, state.focus_seconds
        ),
        "what should i do next" | "what's next" | "my next task" => state
            .tasks
            .iter()
            .find(|t| !t.done)
            .map(|t| {
                format!(
                    "Start with {}. Give it {} minutes.",
                    t.title, state.focus_duration
                )
            })
            .unwrap_or_else(|| "Choose one small task and write its first step.".into()),
        "mark task done" | "complete task" | "काम पूरा हुआ" | "কাজ শেষ" =>
        {
            let task = state
                .tasks
                .iter_mut()
                .find(|t| !t.done)
                .ok_or("You have no open tasks.")?;
            task.done = true;
            state.record();
            "Task completed.".into()
        }
        "list my tasks" | "list tasks" | "मेरे काम बताओ" => {
            let open: Vec<_> = state
                .tasks
                .iter()
                .filter(|t| !t.done)
                .map(|t| t.title.as_str())
                .collect();
            if open.is_empty() {
                "You have no open tasks.".into()
            } else if open.len() > 5 {
                format!(
                    "{}. Plus {} more in Focus.",
                    open[..5].join(". "),
                    open.len() - 5
                )
            } else {
                open.join(". ")
            }
        }
        "workout done" | "completed gym" | "completed gym today" | "gym ho gaya" | "जिम हो गया" => {
            state.exercise(true)?
        }
        "missed gym" | "missed gym today" | "gym miss ho gaya" | "आज जिम छूट गया" => {
            state.exercise(false)?
        }
        "next workout" | "when is my next workout" | "move my missed workout" => {
            state.next_workout()
        }
        "my greetings" | "list greetings" => state.list_drafts(false),
        "post calendar" | "list posts" => state.list_drafts(true),
        "next lesson" | "my next lesson" => {
            let lesson = catalog::lessons().iter().find(|l| {
                (state.skill_track.is_empty() || l.track == state.skill_track)
                    && !state.lessons.contains(l.id)
            });
            lesson
                .map(|l| format!("{} · {} · {}", l.track, l.title, l.duration))
                .unwrap_or_else(|| "All lessons completed in this track.".into())
        }
        "complete lesson" | "lesson done" => {
            let next = catalog::lessons()
                .iter()
                .find(|l| {
                    (state.skill_track.is_empty() || l.track == state.skill_track)
                        && !state.lessons.contains(l.id)
                })
                .ok_or("No unfinished lesson here.")?;
            state.lessons.insert(next.id.into());
            state.record();
            format!("Lesson completed · {}.", next.title)
        }
        _ => return parameterized(state, raw, q, clock, locale),
    };
    Ok(Some(message))
}

fn parameterized(
    state: &mut LifeState,
    raw: &str,
    q: &str,
    clock: &Clock,
    locale: &str,
) -> Result<Option<String>, &'static str> {
    let message=if let Some(c)=pattern!(r"^(?:i )?(?:log|drank|add) (a|one|[0-9]{1,2}) (?:glass|glasses)(?: of)? water(?: today)?$").captures(q){
        let n=c[1].parse::<i16>().unwrap_or(1);
        if n==0 {return Err("Choose 1 to 20 glasses.");}
        state.water(n,locale)?
    }else if q.starts_with("saved ") || q.starts_with("i saved ") || q.starts_with("skipped coffee ") || q.starts_with("i skipped coffee ") {
        let expanded=math::expand(&math::ungroup(q).ok_or("Check the amount.")?);
        let m=pattern!(r"^(?:i )?(?:saved|skipped coffee) (?:₹\s*|rs\.? |inr )?([0-9]{1,9})(?: rupees?| rs| inr)?$").captures(&expanded).ok_or("Check the amount.")?;
        let amount=m[1].parse::<u32>().ok().filter(|v|*v>0).ok_or("Enter a positive amount.")?;
        state.saved_inr=state.saved_inr.checked_add(amount).filter(|v|*v<=i32::MAX as u32).ok_or("That amount is too large.")?;
        state.record();format!("Saved ₹{amount}. That’s ₹{} this month.",state.saved_inr)
    }else if let Some(c)=pattern!(r"^(?:i )?(?:read|log) ([0-9]{1,5}) pages?(?: today)?$").captures(q){
        state.read(c[1].parse().map_err(|_|"Check the page count.")?)?
    }else if let Some(c)=pattern!(r"^set (?:my )?reading goal to ([0-9]{1,3}) pages?(?: a day)?$").captures(q){
        let n=c[1].parse().ok().filter(|v|(1..=500).contains(v)).ok_or("Choose 1 to 500 pages per day.")?;
        state.reading_goal=n;format!("Daily goal set to {n} pages.")
    }else if let Some(c)=pattern!(r"^(?:start focus for|study for|focus for|start a study timer for|start a focus session for) ([0-9]{1,3}) (?:min|mins|minutes?)$").captures(q)
        .or_else(||pattern!(r"^([0-9]{1,3}) (?:min|mins|minutes?|मिनट) (?:ka focus timer lagao|ka study timer lagao|padhai shuru karo|ke liye focus karo|का फोकस टाइमर लगाओ|पढ़ाई शुरू करो|के लिए फोकस करो)$").captures(q)) {
        state.focus(Some(c[1].parse().map_err(|_|"Choose a short focus length.")?),clock.utc.timestamp_millis())?
    }else if let Some(c)=pattern!(r"(?i)^(?:add task|add a task|काम जोड़ो|কাজ যোগ করো) (.+)$").captures(raw){
        state.add_task(c[1].trim())?
    }else if let Some(c)=pattern!(r"(?i)^add book (.+?)(?: with ([0-9]{1,6}) pages?)?$").captures(raw){
        let title=c[1].trim();
        let total=c.get(2).map_or(0,|v|v.as_str().parse::<u32>().unwrap_or(u32::MAX));
        if !safe_label(title,100) || total>100_000 || state.books.len()>=100 {return Err("Check your title and page count.");}
        if state.books.iter().any(|b|b.title.eq_ignore_ascii_case(title)){return Err("That title is already on your shelf.");}
        state.books.insert(0,Book{title:title.into(),page:0,total});"Added to your reading shelf.".into()
    }else if let Some(title)=q.strip_prefix("resume book "){
        let i=state.books.iter().position(|b|b.title.to_lowercase()==title).ok_or("Choose a book from your shelf.")?;
        let book=state.books.remove(i);
        let message=format!("{} · page {}.",book.title,book.page);
        state.books.insert(0,book);message
    }else if let Some(c)=pattern!(r"(?i)^add event (.+) on ([0-9]{4}-[0-9]{2}-[0-9]{2})$").captures(raw) {
        let date=c[2].parse::<NaiveDate>().ok().filter(|d|*d>=clock.date()).ok_or("Choose today or a future date.")?;
        let title=c[1].trim();
        if state.events.len()>=64 || !safe_label(title,100) {return Err("Check the event title.");}
        if state.events.iter().any(|e|e.date==date && e.title.eq_ignore_ascii_case(title)){return Err("Already on your calendar.");}
        state.events.push(Event{date,title:title.into()});state.events.sort_by_key(|e|e.date);
        state.next_workout()
    }else if let Some(c)=pattern!(r"(?i)^watch price (.+) at ₹?([0-9]{1,8})$").captures(raw) {
        let price=c[2].parse().ok().filter(|n|*n>0).ok_or("Choose a positive target price.")?;
        if !safe_label(&c[1],100){return Err("Use a short item name.");}
        state.offers.retain(|offer|!offer.item.eq_ignore_ascii_case(&c[1]));
        state.offers.insert(0,Offer{item:c[1].into(),price});state.offers.truncate(50);
        "Price saved locally for comparison.".into()
    }else if let Some(name)=q.strip_prefix("choose track ").or_else(||q.strip_prefix("learn ")){
        let Some(lesson)=catalog::lessons().iter().find(|l|l.track.to_lowercase()==name) else {return Ok(None)};
        state.skill_track=lesson.track.into();
        format!("Selected {}. Try {}.",lesson.track,lesson.title)
    }else if let Some(c)=pattern!(r"(?i)^save (greeting|post)(?: on ([0-9]{4}-[0-9]{2}-[0-9]{2}))? (.+)$").captures(raw){
        let date=if let Some(value)=c.get(2){Some(value.as_str().parse::<NaiveDate>().ok()
            .filter(|d|*d>=clock.date()).ok_or("Choose today or a future date.")?)}else{None};
        state.save_draft(&c[3],c[1].eq_ignore_ascii_case("post"),date)?
    }else{return Ok(None)};
    Ok(Some(message))
}
