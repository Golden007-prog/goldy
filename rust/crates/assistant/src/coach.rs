//! Local goal tools. Opening a timer, checklist or draft does not initiate an external action.
use crate::{
    Action, LifeState,
    catalog::{self, CoachTool, Routine},
    clock::{Clock, minute},
    router::Step,
};
use chrono::{Days, NaiveDate};
use serde::{Deserialize, Serialize};

pub const COUNT: usize = 420 * 20;
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Coach {
    id: u16,
    checked: u16,
    tally: u16,
    target: u16,
    started_ms: Option<i64>,
    elapsed: u32,
}

impl Coach {
    pub fn at(id: usize) -> Option<Self> {
        (id < COUNT).then_some(Self {
            id: id as u16,
            checked: 0,
            tally: 0,
            target: 5,
            started_ms: None,
            elapsed: 0,
        })
    }

    pub fn id(&self) -> usize {
        self.id as usize
    }
    pub fn activity(&self) -> Option<&'static Routine> {
        catalog::routines().get(self.id() / 20)
    }
    pub fn tool(&self) -> &'static CoachTool {
        &catalog::coach_tools()[self.id() % 20]
    }
    pub fn command(&self) -> Option<String> {
        Some(format!(
            "{} to {}",
            self.tool().phrase,
            self.activity()?.trigger
        ))
    }
    pub fn valid(&self) -> bool {
        self.id() < COUNT
            && self.tally <= 999
            && (1..=999).contains(&self.target)
            && self.elapsed <= 86400
            && self
                .started_ms
                .is_none_or(|start| (0..=253402300799999).contains(&start) && self.timer_tool())
            && self.checked.checked_shr(self.steps().len() as u32) == Some(0)
    }
    fn timer_tool(&self) -> bool {
        matches!(self.id() % 20, 2..=4)
    }
    pub fn steps(&self) -> Vec<String> {
        let Some(activity) = self.activity() else {
            return vec![];
        };
        let mut steps: Vec<_> = activity
            .instruction
            .trim_end_matches('.')
            .split(". ")
            .map(|phrase| format!("{phrase}."))
            .collect();
        steps.push(
            match activity.route {
                "life:books" => "Mark where to pick up next time.",
                "life:gym" => "Check how you feel before doing more.",
                "life:money" => "Note the cost or saving before making a decision.",
                "life:skills" => "Try one example without looking at your notes.",
                "life:focus" => "Write down where you stopped.",
                "family" => "Pick a good time for the next conversation.",
                _ => "Review names, permissions and private details before sharing.",
            }
            .to_owned(),
        );
        steps
    }
    fn elapsed_at(&self, now: i64) -> Option<u32> {
        match self.started_ms {
            None => Some(self.elapsed),
            Some(start) if start <= now && start >= 0 => {
                Some((i64::from(self.elapsed) + (now - start) / 1000).min(86400) as u32)
            }
            _ => None,
        }
    }
    pub fn timer(&self, now: i64) -> Option<String> {
        let seconds = self.elapsed_at(now)?;
        let display = |n: u32| format!("{:02}:{:02}", n / 60, n % 60);
        Some(match self.id() % 20 {
            2 => display(300u32.saturating_sub(seconds)),
            3 => display(seconds),
            4 if seconds < 120 => format!("Start · {}", display(120 - seconds)),
            4 if seconds < 150 => format!("Rest · {}", display(150 - seconds)),
            4 if seconds < 270 => format!("Finish · {}", display(270 - seconds)),
            4 => "Done".into(),
            _ => return None,
        })
    }

    pub fn guide(&self, today: NaiveDate) -> Option<String> {
        if !self.valid() {
            return None;
        }
        let routine = self.activity()?;
        let title = routine.title;
        let trigger = routine.trigger;
        let steps = self.steps();
        let first = steps.first()?;
        Some(match self.id() % 20 {
            0 => steps
                .iter()
                .enumerate()
                .map(|(i, text)| {
                    format!(
                        "{} {}. {text}",
                        if self.checked & (1 << i) == 0 {
                            "☐"
                        } else {
                            "✓"
                        },
                        i + 1
                    )
                })
                .collect::<Vec<_>>()
                .join("\n"),
            1 => steps
                .iter()
                .enumerate()
                .find(|(i, _)| self.checked & (1 << i) == 0)
                .map(|(i, text)| format!("Step {} of {} · {text}", i + 1, steps.len()))
                .unwrap_or_else(|| "Every step is complete.".into()),
            2 => format!("{first} Try five minutes. Say “start coach timer” when ready."),
            3 => format!(
                "Start timing when you begin to {trigger}. Pause when you reach the final step."
            ),
            4 => format!(
                "Work for two minutes, rest for 30 seconds, then try two more minutes. {first}"
            ),
            5 => format!(
                "{title} · {} attempts. Say “add an attempt” after each try.",
                self.tally
            ),
            6 => format!(
                "For the week of {today}, choose two days to {trigger}. Leave a rest day in between."
            ),
            7 => format!(
                "{title} · {} of {}. Say “set coach target to 10” to adjust.",
                self.tally, self.target
            ),
            8 => format!(
                "For {title}, set a finish time and work backwards. Try “finish by 18:00 in 25 minutes”."
            ),
            9 => format!(
                "For {title}, divide remaining units by days available. Try “pace 12 units over 5 days”."
            ),
            10 => format!(
                "For {title}, include the whole cost before deciding. Try “budget 500 at 70 each”."
            ),
            11 => format!(
                "Is it urgent to {trigger}? How big is the impact? Try “urgent and high impact”."
            ),
            12 => format!("After an existing habit, I will {trigger}. {first}"),
            13 => format!(
                "If I am interrupted while I {trigger}, I will save my place. Next time, {first}"
            ),
            14 => format!(
                "Without looking at your notes, what is the first step to {trigger}? Say “reveal coach step” to check."
            ),
            15 => format!(
                "Explain how to {trigger} to a beginner. Give one example, then describe a limitation."
            ),
            16 => format!("I’m planning to {trigger}. Could you check in with me later?"),
            17 => format!(
                "What went well while trying to {trigger}? What would you change next time?"
            ),
            18 => {
                format!("Suggested next task · {first} Add it to Focus only if it fits your plan.")
            }
            19 => {
                let dates = [1, 3, 7].map(|d| today.checked_add_days(Days::new(d)));
                format!(
                    "{title} · Review on {}, {} and {}.",
                    dates[0]?, dates[1]?, dates[2]?
                )
            }
            _ => return None,
        })
    }
}

pub fn latest_start(finish: u16, minutes: u16) -> Option<String> {
    if finish >= 1440 || !(1..=999).contains(&minutes) {
        return None;
    }
    let start = (finish + 1440 - minutes) % 1440;
    Some(format!(
        "{:02}:{:02}{}",
        start / 60,
        start % 60,
        if minutes > finish {
            " the previous day"
        } else {
            ""
        }
    ))
}

pub(crate) fn resolve(
    state: &mut LifeState,
    q: &str,
    clock: &Clock,
) -> Result<Option<Step>, &'static str> {
    let now = clock.utc.timestamp_millis();
    if let Some((phrase, trigger)) = q.split_once(" to ")
        && let Some(index) = catalog::coach_tools()
            .iter()
            .position(|tool| tool.phrase == phrase)
        && let Some(activity) = catalog::routine(trigger)
    {
        let id = activity.id * 20 + index;
        if state
            .coach
            .is_some_and(|coach| coach.id() != id && coach.started_ms.is_some())
        {
            return Err("Pause your coach timer before switching activities.");
        }
        let next = state
            .coach
            .filter(|c| c.id() == id)
            .or_else(|| Coach::at(id))
            .ok_or("Choose a tool.")?;
        let tool = next.tool();
        let text = next
            .guide(clock.date())
            .ok_or("Choose a different activity.")?;
        let title = format!("{} · {}", activity.title, tool.title);
        state.coach = Some(next);
        return Ok(Some(Step::proposal(
            tool.hint,
            Action::Preview { title, text },
        )));
    }
    let Some(coach) = &mut state.coach else {
        return Ok(None);
    };
    let number = coach.id() % 20;
    let response = match q {
        "close coach" => {
            state.coach = None;
            "Coach closed.".into()
        }
        "show coach" | "coach progress" => {
            coach.guide(clock.date()).ok_or("Choose an activity.")?
        }
        "reveal coach step" if number == 14 => {
            coach.steps().first().cloned().ok_or("Choose a step.")?
        }
        "add an attempt" | "log an attempt" if matches!(number, 5 | 7) => {
            if coach.tally >= 999 {
                return Err("The counter is full.");
            }
            coach.tally += 1;
            coach.guide(clock.date()).ok_or("Choose an activity.")?
        }
        "start coach timer" if coach.timer_tool() => {
            if coach.started_ms.is_some() {
                return Err("The coach timer is already running.");
            }
            coach.started_ms = Some(now);
            "Coach timer started.".into()
        }
        "pause coach timer" if coach.timer_tool() => {
            if coach.started_ms.is_none() {
                return Err("No coach timer is running.");
            }
            coach.elapsed = coach.elapsed_at(now).ok_or("Check your clock.")?;
            coach.started_ms = None;
            "Coach timer paused.".into()
        }
        "coach timer" if coach.timer_tool() => coach.timer(now).ok_or("Check your clock.")?,
        "urgent and high impact" if number == 11 => {
            "Start now. Protect time for the first step.".into()
        }
        "urgent and low impact" if number == 11 => "Do the smallest useful version today.".into(),
        "later and high impact" if number == 11 => "Reserve a quiet block this week.".into(),
        "later and low impact" if number == 11 => {
            "Set this aside and reconsider at the end of the week.".into()
        }
        _ => {
            if number <= 1
                && let Some(c) = pattern!(r"^(check|uncheck) step ([0-9]{1,2})$").captures(q)
            {
                let index = c[2]
                    .parse::<usize>()
                    .ok()
                    .filter(|v| (1..=coach.steps().len()).contains(v))
                    .ok_or("Choose a step in this list.")?;
                if &c[1] == "check" {
                    coach.checked |= 1 << (index - 1);
                } else {
                    coach.checked &= !(1 << (index - 1));
                }
                coach.guide(clock.date()).ok_or("Choose a step.")?
            } else if number == 7
                && let Some(value) = q.strip_prefix("set coach target to ")
            {
                coach.target = value
                    .parse()
                    .ok()
                    .filter(|n| (1..=999).contains(n))
                    .ok_or("Choose a target from 1 to 999.")?;
                coach.guide(clock.date()).ok_or("Choose a target.")?
            } else if number == 8
                && let Some(c) = pattern!(r"^finish by (.+) in ([0-9]{1,3}) minutes?$").captures(q)
            {
                let time = minute(&c[1]).ok_or("Check the finish time.")?;
                let duration = c[2].parse().map_err(|_| "Check the duration.")?;
                format!(
                    "Start by {}.",
                    latest_start(time, duration).ok_or("Check the duration.")?
                )
            } else if number == 9
                && let Some(c) =
                    pattern!(r"^pace ([0-9]{1,3}) units? over ([0-9]{1,3}) days?$").captures(q)
            {
                let count = c[1]
                    .parse::<u16>()
                    .map_err(|_| "Check the number of units.")?;
                let days = c[2]
                    .parse::<u16>()
                    .ok()
                    .filter(|n| (1..=365).contains(n))
                    .ok_or("Choose 1 to 365 days.")?;
                format!("{} units per day.", count.div_ceil(days))
            } else if number == 10
                && let Some(c) = pattern!(r"^budget ([0-9]{1,8}) at ([0-9]{1,8}) each$").captures(q)
            {
                let amount = c[1].parse::<u32>().map_err(|_| "Check the budget.")?;
                let price = c[2]
                    .parse::<u32>()
                    .ok()
                    .filter(|v| *v > 0)
                    .ok_or("Use a positive price.")?;
                format!("{} items fit. ₹{} left.", amount / price, amount % price)
            } else {
                return Ok(None);
            }
        }
    };
    Ok(Some(Step::message(response)))
}
