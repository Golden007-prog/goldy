//! Pure target ranking and policy. A step is an untrusted proposal until the native
//! host rechecks consent, voice authority, target identity and the focused window.
use crate::{App, Appearance, Command, Direction, Label, Mode, Screen, Selection, Target, safety};
use serde::Serialize;

pub const STALE: &str = "Point again. The screen or selection changed.";
pub const UNAVAILABLE: &str = "I can’t find one safe control here.";
pub const GUIDANCE: &str = "Tap it yourself, or enable direct commands in Voice → Cursor.";
pub const MANUAL: &str = "Please finish this step yourself.";
pub const BLOCKED: &str = "Paused for safety. Please handle payments and private codes yourself.";
pub const STOPPED: &str = "Listening and replies paused.";

#[derive(Debug, Clone, PartialEq, Serialize)]
#[serde(tag = "kind", rename_all = "snake_case")]
pub enum Step {
    Highlight {
        selection: Selection,
        message: String,
    },
    Activate {
        selection: Selection,
    },
    Change {
        selection: Selection,
        command: Command,
    },
    End {
        message: String,
    },
}
impl Step {
    fn end(message: &str) -> Self {
        Self::End {
            message: message.into(),
        }
    }
    fn highlight(selection: Selection, message: impl Into<String>) -> Self {
        Self::Highlight {
            selection,
            message: message.into(),
        }
    }
    pub fn selection(&self) -> Option<&Selection> {
        match self {
            Self::Highlight { selection, .. }
            | Self::Activate { selection }
            | Self::Change { selection, .. } => Some(selection),
            _ => None,
        }
    }
    pub fn proposes_action(&self) -> bool {
        matches!(self, Self::Activate { .. } | Self::Change { .. })
    }
}

/// Prefer a nearby control in the same row/column. A tie or an off-screen
/// neighbor is never resolved by the order in which a platform returned nodes.
fn next<'a>(
    current: &Target,
    direction: Direction,
    candidates: &[&'a Target],
) -> Option<&'a Target> {
    let mut best = None;
    let mut score = i32::MAX;
    let (x, y) = current.center();
    for &candidate in candidates {
        let (cx, cy) = candidate.center();
        let (dx, dy) = (cx - x, cy - y);
        let (along, across) = match direction {
            Direction::Left => (-dx, dy.abs()),
            Direction::Right => (dx, dy.abs()),
            Direction::Up => (-dy, dx.abs()),
            Direction::Down => (dy, dx.abs()),
        };
        let height = current.bounds.height().max(candidate.bounds.height());
        if along <= 0 || along > 6 * height || across > (2 * along).min(3 * height) {
            continue;
        }
        let cost = along + 2 * across;
        if cost < score {
            score = cost;
            best = Some(candidate);
        } else if cost == score {
            best = None;
        }
    }
    best
}

fn explain(label: Label, bengali: bool) -> String {
    let (english, bn) = match label {
        Label::Search | Label::Query => {
            ("This is where you enter a search.", "এখানে খোঁজার জন্য লিখুন।")
        }
        Label::TestVoice => (
            "Try your voice privately. Start the check yourself.",
            "আপনার ফোনেই কণ্ঠ পরীক্ষা করুন।",
        ),
        Label::TeachWake => (
            "Teach your usual pace with two short readings.",
            "নিজে দুবার হে গোল্ডি বলুন।",
        ),
        Label::Result => ("This opens the selected result.", "এই ফলাফলটি খুলুন।"),
        Label::Pointer => ("Choose a control first.", "প্রথমে একটি বোতাম বেছে নিন।"),
        Label::Theme => ("Switches between light and dark.", "আলো বা অন্ধকার বেছে নিন।"),
        _ => {
            return if bengali {
                format!("{} খুলতে এখানে চাপুন।", label.title())
            } else {
                format!("This opens {}.", label.title())
            };
        }
    };
    if bengali { bn.into() } else { english.into() }
}

fn named(label: Label, direct: bool, screen: &Screen, now_ms: u64, prefs: &Appearance) -> Step {
    let matches: Vec<_> = screen
        .ordered()
        .into_iter()
        .filter(|t| t.label == label)
        .collect();
    if matches.len() > 9 {
        return Step::end("Too many matches. Narrow the view first.");
    }
    if matches.iter().any(|t| !screen.clear_target(t)) {
        return Step::end(UNAVAILABLE);
    }
    if matches.len() > 1 {
        let Some(center) = screen.viewport.midpoint() else {
            return Step::end(UNAVAILABLE);
        };
        let mut choice = Selection::new(screen, &center, now_ms);
        choice.choices = matches.into_iter().cloned().collect();
        return Step::highlight(choice, "Which one?");
    }
    let Some(target) = matches.first() else {
        return Step::end(match label {
            Label::TestVoice => "Open Voice → My voice and look for Test my voice.",
            Label::TeachWake => {
                "Set up My voice first. Then scroll to Offline wake phrase in Hands-free."
            }
            _ => UNAVAILABLE,
        });
    };
    let selection = Selection::new(screen, target, now_ms);
    if !direct {
        return Step::highlight(selection, format!("Pointing to {}.", label.title()));
    }
    if !selection.actionable() {
        return Step::end(MANUAL);
    }
    if screen.mode != Mode::Direct {
        return Step::highlight(selection, GUIDANCE);
    }
    if prefs.point_first {
        return Step::highlight(selection, "Say “Tap that” when ready.");
    }
    Step::Activate { selection }
}

pub fn resolve(
    command: &Command,
    previous: Option<&Selection>,
    screen: &Screen,
    now_ms: u64,
    prefs: &Appearance,
) -> Step {
    use Command::*;
    match command {
        Stop => return Step::end(STOPPED),
        Yield => return Step::end("You’re in control."),
        Hide => return Step::end("Cursor hidden."),
        Blocked => return Step::end(BLOCKED),
        FontHelp => {
            return Step::end(
                "Open Settings, then Display and Font size. Move the size slider right.",
            );
        }
        Unsupported => return Step::end(MANUAL),
        _ => (),
    }
    if !screen.valid() {
        return Step::end(UNAVAILABLE);
    }
    let area = screen.viewport;
    let fresh = |t: &Target| Selection::new(screen, t, now_ms);
    match command {
        Show | Grid => {
            let Some(center) = area.midpoint() else {
                return Step::end(UNAVAILABLE);
            };
            let mut selection = fresh(&center);
            if *command == Grid {
                selection.grid = Some(area);
                return Step::highlight(selection, "Choose 1 to 9.");
            }
            return Step::highlight(selection, "Cursor ready.");
        }
        Point { label } => return named(*label, false, screen, now_ms, prefs),
        Direct { label } => return named(*label, true, screen, now_ms, prefs),
        _ => (),
    }
    let Some(current) = previous.filter(|s| s.current(now_ms, screen)) else {
        return Step::end(STALE);
    };
    let ordered = screen.ordered();
    let guide = |t: Option<&Target>| match t.filter(|t| screen.clear_target(t)) {
        Some(target) => Step::highlight(
            fresh(target),
            format!("Pointing to {}.", target.label.title()),
        ),
        None => Step::end(UNAVAILABLE),
    };
    let visual = |target: Option<Target>, continuous: bool| {
        let Some(target) = target else {
            return Step::end(UNAVAILABLE);
        };
        let mut selection = fresh(&target);
        selection.continuous = continuous;
        Step::highlight(selection, "Cursor ready.")
    };
    match command {
        Pick { ordinal, role } => {
            if let Some(grid) = current.grid {
                let Some(cell) = grid.cell(*ordinal) else {
                    return Step::end(STALE);
                };
                let Some(mid) = cell.midpoint() else {
                    return Step::end(STALE);
                };
                let mut selection = fresh(&mid);
                selection.grid = Some(cell);
                return Step::highlight(selection, "Grid position only.");
            }
            if !matches!(ordinal, -1 | 1..=9) {
                return Step::end(STALE);
            }
            let options: Vec<&Target> = if let Some(label) = role {
                ordered.into_iter().filter(|t| t.label == *label).collect()
            } else if !current.choices.is_empty() {
                current.choices.iter().collect()
            } else if current.target.label != Label::Pointer
                && ordered
                    .iter()
                    .filter(|t| t.label == current.target.label)
                    .count()
                    > 1
            {
                ordered
                    .into_iter()
                    .filter(|t| t.label == current.target.label)
                    .collect()
            } else if *ordinal == -1 {
                ordered
            } else {
                return Step::end(STALE);
            };
            guide(
                if *ordinal == -1 {
                    options.last()
                } else {
                    options.get(*ordinal as usize - 1)
                }
                .copied(),
            )
        }
        Cycle { delta } if matches!(delta, -1 | 1) => {
            let index = ordered
                .iter()
                .position(|t| **t == current.target)
                .map(|i| i as i32)
                .unwrap_or(-1);
            guide(ordered.get((index + i32::from(*delta)) as usize).copied())
        }
        Move { direction } => {
            if current.target.label == Label::Pointer {
                visual(
                    area.moved(
                        &current.target,
                        direction.delta(),
                        24,
                        false,
                        screen.density,
                    ),
                    false,
                )
            } else {
                guide(next(&current.target, *direction, &ordered))
            }
        }
        Position { x, y } => visual(area.position(*x, *y, screen.density), false),
        Motion {
            x,
            y,
            dp,
            continuous,
        } => visual(
            area.moved(&current.target, (*x, *y), *dp, *continuous, screen.density),
            *continuous,
        ),
        Annotate { mark } => {
            let mut selection = current.clone();
            selection.mark = *mark;
            Step::highlight(selection, "Hint updated.")
        }
        Freeze | Slower => {
            let mut selection = current.clone();
            selection.continuous = false;
            Step::highlight(selection, "Ready.")
        }
        Options => {
            let mut names = Vec::new();
            for t in ordered {
                if !names.contains(&t.label.title()) {
                    names.push(t.label.title());
                }
                if names.len() == 5 {
                    break;
                }
            }
            Step::highlight(
                current.clone(),
                if names.is_empty() {
                    "Try moving left or right.".into()
                } else {
                    names.join(", ")
                },
            )
        }
        Explain => Step::highlight(
            current.clone(),
            explain(current.target.label, prefs.bengali),
        ),
        Activate | OpenResult => {
            if *command == OpenResult && current.target.label != Label::Result {
                return Step::end(STALE);
            }
            if !current.actionable() {
                return Step::end(MANUAL);
            }
            if screen.mode == Mode::Direct {
                Step::Activate {
                    selection: current.clone(),
                }
            } else {
                Step::highlight(current.clone(), GUIDANCE)
            }
        }
        Edit { .. } | SearchNow | Scroll { .. } => {
            if let Edit { text, .. } = command
                && (text.trim().is_empty() || !safety::safe_draft(text))
            {
                return Step::end(BLOCKED);
            }
            if screen.mode != Mode::Direct {
                return Step::highlight(current.clone(), GUIDANCE);
            }
            match (screen.app, command) {
                (App::YouTube | App::Maps, Scroll { .. }) => (),
                (App::Fixture, Scroll { .. })
                    if ordered.iter().any(|t| t.label == Label::Result) => {}
                (App::Fixture, Edit { .. } | SearchNow) if current.target.label == Label::Query => {
                }
                (App::Fixture, _) => return Step::end(STALE),
                _ => return Step::end(MANUAL),
            }
            Step::Change {
                selection: current.clone(),
                command: command.clone(),
            }
        }
        _ => Step::end(MANUAL),
    }
}
