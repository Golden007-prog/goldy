//! Seven local goal workflows. A preview cannot schedule an alert, change a target, or send a draft.
use crate::{
    Action, LifeState,
    catalog::{self, Routine},
    clock::{self, Clock, DAYS},
    router::Step,
    safety::digits,
};
use chrono::{Datelike, Days, NaiveDate};
use serde::{Deserialize, Serialize};
use std::{collections::HashMap, sync::LazyLock};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Area {
    Books,
    Gym,
    Money,
    Skills,
    Focus,
    Family,
    Post,
}
pub const AREAS: [Area; 7] = [
    Area::Books,
    Area::Gym,
    Area::Money,
    Area::Skills,
    Area::Focus,
    Area::Family,
    Area::Post,
];

impl Area {
    pub fn id(self) -> &'static str {
        match self {
            Self::Books => "books",
            Self::Gym => "gym",
            Self::Money => "money",
            Self::Skills => "skills",
            Self::Focus => "focus",
            Self::Family => "family",
            Self::Post => "post",
        }
    }
    pub fn title(self) -> &'static str {
        match self {
            Self::Books => "Reading",
            Self::Gym => "Fitness",
            Self::Money => "Saving",
            Self::Skills => "Learning",
            Self::Focus => "Focus",
            Self::Family => "Family",
            Self::Post => "Posting",
        }
    }
    pub fn route(self) -> &'static str {
        match self {
            Self::Books => "life:books",
            Self::Gym => "life:gym",
            Self::Money => "life:money",
            Self::Skills => "life:skills",
            Self::Focus => "life:focus",
            Self::Family => "family",
            Self::Post => "post",
        }
    }
    fn weekdays(self) -> &'static [u8] {
        match self {
            Self::Books => &[0, 1, 2, 3, 4, 5, 6],
            Self::Gym => &[0, 2, 5],
            Self::Money => &[1, 4, 6],
            Self::Skills => &[0, 1, 3, 5],
            Self::Focus => &[0, 1, 2, 3, 4],
            Self::Family => &[5, 6],
            Self::Post => &[0, 3, 5],
        }
    }
    fn outcome(self) -> &'static str {
        match self {
            Self::Books => "Close the text and recall one detail without looking.",
            Self::Gym => "Record how the session felt. Leave recovery time before another workout.",
            Self::Money => {
                "Compare the full cost with what you had planned. No decision is needed yet."
            }
            Self::Skills => "Try one part on a new example and keep the result.",
            Self::Focus => "Compare your result with the finish line you set.",
            Self::Family => "Think of one thing you learned and a kind follow-up question.",
            Self::Post => "Read the draft aloud and remove any identifying details.",
        }
    }
    fn find(q: &str) -> Option<Self> {
        AREAS
            .into_iter()
            .find(|v| v.id() == q || v.title().eq_ignore_ascii_case(q))
    }
}

/// Only indexes into the offline content are saved. Free text is not executable plan data.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Week {
    pub area: Area,
    pub start: NaiveDate,
    pub minutes: u8,
    pub time: u16,
    pub pages: u8,
    pub saving: u32,
    /// One entry per calendar day starting at start. Zero is a free day.
    tasks: [u8; 7],
    done: u8,
    activity: Option<u16>,
    video: bool,
}
impl Week {
    pub fn valid(&self) -> bool {
        if !(1..=90).contains(&self.minutes)
            || self.time >= 1440
            || self.pages > 60
            || self.saving > 99999
            || self.done >= 128
            || self.start.checked_add_days(Days::new(6)).is_none()
            || (self.pages > 0) != (self.area == Area::Books)
            || (self.saving > 0) != (self.area == Area::Money)
            || (self.video && self.area != Area::Skills)
        {
            return false;
        }
        let max = match self.activity {
            Some(id) => {
                let Some(routine) = catalog::routines().get(usize::from(id / 10)) else {
                    return false;
                };
                if self.area.route() != routine.route {
                    return false;
                }
                catalog::week_styles()[usize::from(id % 10)].days.len() as u8
            }
            None => 7,
        };
        let mut seen = 0u8;
        for (index, n) in self.tasks.iter().copied().enumerate() {
            if n > max || (n == 0 && self.complete(index)) {
                return false;
            }
            if n > 0 {
                if seen & (1 << n) != 0 {
                    return false;
                }
                seen |= 1 << n;
            }
        }
        seen != 0
    }
    pub fn date(&self, offset: usize) -> Option<NaiveDate> {
        if offset >= 7 {
            return None;
        }
        self.start.checked_add_days(Days::new(offset as u64))
    }
    pub fn complete(&self, offset: usize) -> bool {
        offset < 7 && (self.done & (1 << offset)) != 0
    }
    /// Only a free future day is eligible. Never displace an existing or completed task.
    pub fn move_later(
        &mut self,
        offset: usize,
        today: NaiveDate,
        busy: &[NaiveDate],
    ) -> Option<NaiveDate> {
        if self.complete(offset) || *self.tasks.get(offset)? == 0 {
            return None;
        }
        for i in offset + 1..7 {
            let day = self.date(i)?;
            if self.tasks[i] == 0 && day >= today && !busy.contains(&day) {
                self.tasks.swap(offset, i);
                return Some(day);
            }
        }
        None
    }
    pub fn task(&self, offset: usize) -> Option<String> {
        let index = usize::from(self.tasks.get(offset)?.checked_sub(1)?);
        if let Some(id) = self.activity {
            let activity = catalog::routines().get(usize::from(id / 10))?;
            let style = &catalog::week_styles()[usize::from(id % 10)];
            let (first, remaining) = activity
                .instruction
                .split_once(". ")
                .unwrap_or((activity.instruction, self.area.outcome()));
            return Some(match index {
                0 => style.prepare.into(),
                1 => format!("{}.", first.trim_end_matches('.')),
                2 => remaining.into(),
                3 if style.days.len() == 5 => match id % 10 {
                    5 => "Check the same measure halfway through. Note what changed.",
                    7 => "Make a list of unfinished steps. Reserve time for one correction.",
                    _ => "Test one different way around the obstacle. Change only one thing.",
                }
                .into(),
                _ => style.checkpoint.into(),
            });
        }
        let goal = if self.video { "video" } else { self.area.id() };
        include_str!("../data/starter.tsv")
            .lines()
            .find_map(|line| {
                let (name, tasks) = line.split_once('\t')?;
                if name != goal {
                    return None;
                }
                tasks.split('\t').nth(index).map(str::to_owned)
            })
    }

    pub fn summary(&self) -> String {
        let mut title = format!(
            "{} · {} min at {:02}:{:02}",
            self.area.title(),
            self.minutes,
            self.time / 60,
            self.time % 60
        );
        if self.pages > 0 {
            title.push_str(&format!(" · {} pages per day", self.pages));
        }
        if self.saving > 0 {
            title.push_str(&format!(" · ₹{} per month", self.saving));
        }
        for offset in 0..7 {
            if let (Some(day), Some(task)) = (self.date(offset), self.task(offset)) {
                title.push_str(&format!(
                    "\n{} {} · {}",
                    day.format("%a %d %b"),
                    if self.complete(offset) { "✓" } else { "" },
                    task
                ));
            }
        }
        title
    }
    fn base(area: Area, date: NaiveDate) -> Self {
        Self {
            area,
            start: date,
            minutes: match area {
                Area::Focus => 25,
                Area::Money | Area::Family => 10,
                _ => 20,
            },
            time: if area == Area::Gym { 450 } else { 1110 },
            pages: if area == Area::Books { 10 } else { 0 },
            saving: if area == Area::Money { 2000 } else { 0 },
            tasks: [0; 7],
            done: 0,
            activity: None,
            video: false,
        }
    }
    pub fn for_activity(id: usize, date: NaiveDate) -> Option<Self> {
        let item = catalog::routines().get(id / 10)?;
        let style = catalog::week_styles().get(id % 10)?;
        let area = AREAS.into_iter().find(|a| a.route() == item.route)?;
        let mut week = Self::base(area, date);
        week.minutes = style.minutes;
        week.activity = Some(id as u16);
        for (step, &offset) in style.days.iter().enumerate() {
            week.tasks[offset as usize] = step as u8 + 1;
        }
        week.valid().then_some(week)
    }
    pub fn starter(area: Area, date: NaiveDate, request: &str) -> Option<Self> {
        if request.len() > 2048 {
            return None;
        }
        let mut week = Self::base(area, date);
        let input = digits(&request.to_lowercase());
        let q = input.as_str();
        if let Some(c) =
            pattern!(r"(?:^| )(?:at|by) ([0-9]{1,2}(?::[0-9]{2})? *(?:am|pm)?)(?: |$)").captures(q)
        {
            week.time = clock::minute(c[1].trim())?;
        } else if q.contains("morning") || q.contains("breakfast") {
            week.time = 480;
        } else if q.contains("after dinner") {
            week.time = 1260;
        }
        if let Some(c) = pattern!(r"([0-9]+) *(?:minutes?|mins?|मिनट|মিনিট|நிமிட|నిమిష)").captures(q)
        {
            week.minutes = c[1].parse().ok().filter(|v| (5..=90).contains(v))?;
        }
        if area == Area::Books
            && let Some(c) = pattern!(r"([0-9]+) *(?:pages?|पन्ने|पेज|পাতা|পৃষ্ঠা)").captures(q)
        {
            week.pages = c[1].parse().ok().filter(|v| (1..=60).contains(v))?;
        }
        if area == Area::Money
            && let Some(c) = pattern!(r"(?:save |₹|rs\.? |inr )([0-9,]+)").captures(q)
        {
            week.saving = crate::math::ungroup(&c[1])?
                .parse()
                .ok()
                .filter(|v| (1..=99999).contains(v))?;
        }
        week.video = area == Area::Skills
            && ["video", "editing", "वीडियो", "ভিডিও"]
                .iter()
                .any(|s| q.contains(s));
        let mut active: Vec<_> = q
            .split_whitespace()
            .filter_map(|word| clock::weekday(word.trim_end_matches(',')))
            .collect();
        if q.contains("weekend") {
            active = vec![5, 6];
        } else if q.contains("weekday") {
            active = vec![0, 1, 2, 3, 4];
        } else if q.contains("every day") || q.contains("daily") || q.contains("each day") {
            active = (0..7).collect();
        } else if active.is_empty()
            && let Some(c) =
                pattern!(r"\b([0-9]+) (?:times|days|sessions|workouts) (?:a|each|per|every) week")
                    .captures(q)
        {
            let count = c[1].parse::<u8>().ok().filter(|v| (1..=7).contains(v))?;
            active = (0..count).map(|i| i * 7 / count).collect();
        }
        if active.is_empty() {
            active = area.weekdays().to_vec();
        }
        let mut n = 0;
        for index in 0..7 {
            let day = week.date(index)?.weekday().num_days_from_monday() as u8;
            if active.contains(&day) {
                n += 1;
                week.tasks[index] = n;
            }
        }
        week.valid().then_some(week)
    }
}

fn suggest(q: &str) -> Option<Area> {
    let words = q.split_whitespace().collect::<Vec<_>>();
    let groups: &[(Area, &[&str])] = &[
        (
            Area::Books,
            &[
                "read",
                "books",
                "reading",
                "pages",
                "पढ़ना",
                "पेज",
                "কিতাব",
                "বই",
                "পৃষ্ঠা",
            ],
        ),
        (
            Area::Gym,
            &[
                "gym",
                "fitness",
                "workouts",
                "workout",
                "exercise",
                "जिम",
                "জিম",
            ],
        ),
        (
            Area::Money,
            &["save", "saving", "money", "savings", "बचत", "बचाना", "সঞ্চয়"],
        ),
        (
            Area::Skills,
            &[
                "learn",
                "learning",
                "skill",
                "skills",
                "editing",
                "सीखना",
                "শিখতে",
            ],
        ),
        (
            Area::Focus,
            &["focus", "study", "procrastinating", "पढ़ाई", "পড়াশোনা"],
        ),
        (Area::Family, &["family", "parents", "परिवार", "পরিবার"]),
        (
            Area::Post,
            &["post", "posts", "posting", "publish", "पोस्ट", "পোস্ট"],
        ),
    ];
    let mut goals = groups
        .iter()
        .filter(|(_, names)| names.iter().any(|word| words.contains(word)));
    let first = goals
        .next()
        .map(|x| x.0)
        .or_else(|| q.contains("work out").then_some(Area::Gym));
    if goals.next().is_none() { first } else { None }
}

fn preview(state: &mut LifeState, week: Week) -> Step {
    let text = week.summary();
    let title = format!("{} · review your week", week.area.title());
    state.preview = Some(week);
    Step::proposal(
        "Review your week. Say “save my week” to keep it locally.",
        Action::Preview { title, text },
    )
}

fn coach_command(q: &str) -> Option<Step> {
    let (phrase, trigger) = q.split_once(" to ")?;
    let routine = catalog::routine(trigger)?;
    let label = match phrase {
        "prepare a draft" => "Start a draft with a made-up example.",
        "talk me through how" => "Try one step, then check your work.",
        _ => crate::practice::Tool::from_phrase(phrase)?.instruction(),
    };
    Some(Step::proposal(
        label,
        Action::Preview {
            title: routine.title.into(),
            text: format!("{label}\n{}", routine.instruction),
        },
    ))
}

pub(crate) fn execute(
    state: &mut LifeState,
    q: &str,
    clock: &Clock,
) -> Result<Option<Step>, &'static str> {
    let today = clock.date();
    let step = match q {
        "save my week" | "save this plan" | "save my plan" => {
            let week = state.preview.take().ok_or("Preview a plan first.")?;
            if week.start != today {
                return Err("The date changed. Preview a fresh week first.");
            }
            state.weeks.retain(|w| w.area != week.area);
            state.weeks.insert(0, week);
            Step::message("Saved your week locally. No alerts or targets changed.")
        }
        "discard my plan" | "discard this plan" => {
            state.preview = None;
            Step::message("Preview cleared.")
        }
        "show my week"
        | "open my week"
        | "my weekly plan"
        | "my goal plan"
        | "mera plan dikhao"
        | "मेरा प्लान दिखाओ"
        | "আমার প্ল্যান দেখাও" => {
            let week = state
                .weeks
                .first()
                .ok_or("No saved week yet. Tell me one goal to preview a plan.")?;
            Step::message(week.summary())
        }
        "apply my plan targets" => {
            let week = state.weeks.first().ok_or("Save a plan first.")?;
            match week.area {
                Area::Gym => {
                    state.workout_days = week.tasks.iter().filter(|task| **task > 0).count() as u8
                }
                Area::Money => state.monthly_goal = week.saving,
                Area::Books => state.reading_goal = week.pages.into(),
                _ => return Err("This plan has no automatic tracker target."),
            }
            Step::message("Updated your tracker target.")
        }
        _ => {
            if let Some(c) = pattern!(
                r"^(move|complete) (books|gym|money|skills|focus|family|post) (\w+)( later)?$"
            )
            .captures(q)
            {
                let area = Area::find(&c[2]).ok_or("Choose one goal.")?;
                let day = clock::weekday(&c[3]).ok_or("Choose a weekday.")?;
                let week = state
                    .weeks
                    .iter_mut()
                    .find(|w| w.area == area)
                    .ok_or("Save a week for that goal first.")?;
                let index = (day + 7 - week.start.weekday().num_days_from_monday() as u8) % 7;
                if &c[1] == "move" && c.get(4).is_some() {
                    let busy = state.events.iter().map(|e| e.date).collect::<Vec<_>>();
                    let day = week
                        .move_later(index.into(), today, &busy)
                        .ok_or("No free later day in this plan.")?;
                    return Ok(Some(Step::message(format!(
                        "Moved to {day}. No alert was set."
                    ))));
                }
                if &c[1] != "complete"
                    || c.get(4).is_some()
                    || week.task(index.into()).is_none()
                    || week.date(index.into()).is_none_or(|d| d > today)
                    || week.complete(index.into())
                {
                    return Err("Choose an unfinished step due by today.");
                }
                week.done |= 1 << index;
                return Ok(Some(Step::message("Step marked complete.")));
            }
            if let Some((style, trigger)) = q
                .strip_prefix("make ")
                .and_then(|s| s.split_once(" plan to "))
                && let Some(index) = catalog::week_styles()
                    .iter()
                    .position(|s| s.phrase == style)
                && let Some(r) = catalog::routine(trigger)
            {
                let plan = Week::for_activity(r.id * 10 + index, today)
                    .ok_or("Choose a different week.")?;
                return Ok(Some(preview(state, plan)));
            }
            if let Some(coach) = coach_command(q) {
                return Ok(Some(coach));
            }
            if let Some(trigger) = q
                .strip_prefix("show routine ")
                .or_else(|| q.strip_prefix("guide me to "))
                && let Some(routine) = catalog::routine(trigger)
            {
                return Ok(Some(Step::message(format!(
                    "{} · {}",
                    routine.title, routine.instruction
                ))));
            }
            if !pattern!(r"^(?:(?:set up|setup|create|plan|make|start)(?: a| my| a new)? (?:goal|weekly goal|plan for my goal|weekly plan)|i (?:want|would like|need) to |my goal is to |help me (?:to )?|मेरा लक्ष्य |আমার লক্ষ্য )").is_match(q) {
                return Ok(None);
            }
            let area = suggest(q).ok_or("Which goal would you like to work on?")?;
            let week = Week::starter(area, today, q)
                .ok_or("Check the days, time and target for your goal.")?;
            preview(state, week)
        }
    };
    Ok(Some(step))
}

pub const SCENARIO_COUNT: usize = 420 * 7 * 288;
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize)]
pub struct Scenario {
    pub routine: usize,
    pub day: u8,
    pub minute: u16,
}
impl Scenario {
    pub fn at(index: usize) -> Option<Self> {
        if index >= SCENARIO_COUNT {
            return None;
        }
        Some(Self {
            routine: index / (7 * 288),
            day: ((index / 288) % 7) as u8,
            minute: (index % 288) as u16 * 5,
        })
    }
    pub fn index(self) -> Option<usize> {
        if self.routine >= catalog::routines().len()
            || self.day >= 7
            || self.minute >= 1440
            || !self.minute.is_multiple_of(5)
        {
            return None;
        }
        Some((self.routine * 7 + self.day as usize) * 288 + self.minute as usize / 5)
    }
    pub fn command(self) -> Option<String> {
        let item = catalog::routines().get(self.routine)?;
        if self.minute >= 1440 {
            return None;
        }
        Some(format!(
            "remind me to {} on {} at {:02}:{:02}",
            item.trigger,
            DAYS.get(self.day as usize)?,
            self.minute / 60,
            self.minute % 60
        ))
    }
    pub fn parse(text: &str) -> Option<Self> {
        if text.len() > 720 {
            return None;
        }
        let q = digits(&crate::safety::normalized(crate::strip_wake(text)));
        let q = q.trim_end_matches(['.', '!', '?', '।']);
        let q = q.strip_prefix("please ").unwrap_or(q);
        let q = q.strip_suffix(" please").unwrap_or(q);
        if let Some(command) = q
            .strip_prefix("remind me to ")
            .or_else(|| q.strip_prefix("schedule "))
            .or_else(|| q.strip_prefix("set a reminder to "))
        {
            let (part, time) = command.rsplit_once(" at ")?;
            let (activity, day) = part.rsplit_once(' ')?;
            return resolve(activity.strip_suffix(" on").unwrap_or(activity), day, time);
        }
        let m=pattern!(r"^remind me (?:on )?(\S+) at (.+?) to (.+)$").captures(q)
            .or_else(||pattern!(r"^(?:(?:mujhe|मुझे) )?(\S+) (?:ko |को )?((?:(?:subah|shaam|सुबह|शाम) )?[0-9:]+(?: ?[ap]m)?) (?:baje|बजे) (.+) (?:yaad dilana|yaad dilao|याद दिलाना|याद दिलाओ)$").captures(q))
            .or_else(||pattern!(r"^(?:আমাকে )?(\S+) ((?:(?:সকাল|সন্ধ্যা) )?[0-9:]+) ?টায় (.+) মনে করিয়ে দাও$").captures(q))?;
        resolve(&m[3], &m[1], &m[2])
    }
    pub fn reminder(self, session: &crate::Session) -> Option<Action> {
        let r = catalog::routines().get(self.routine)?;
        let now = Clock::new(session)?;
        let day = DAYS.get(self.day as usize)?.to_lowercase();
        let due_ms = clock::appointment(&now, Some(&day), self.minute)?;
        Some(Action::Reminder {
            title: r.title.into(),
            due_ms,
        })
    }
}
pub fn named_activity(text: &str) -> Option<&'static Routine> {
    static ALIASES: LazyLock<HashMap<&str, &str>> = LazyLock::new(|| {
        include_str!("../data/reminders.tsv")
            .lines()
            .filter_map(|r| r.split_once('\t'))
            .collect()
    });
    catalog::routine(ALIASES.get(text).copied().unwrap_or(text))
}
fn resolve(activity: &str, day: &str, time: &str) -> Option<Scenario> {
    Some(Scenario {
        routine: named_activity(activity)?.id,
        day: clock::weekday(day)?,
        minute: clock::minute(time)?,
    })
}
