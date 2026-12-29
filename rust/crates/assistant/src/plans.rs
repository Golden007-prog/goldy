//! 32 actual calculators, each with 16 indexed rates and 1024 indexed quantities.
//! A custom rate is still useful, but never expands the published preset count.
use crate::{
    math::{fmt, ungroup},
    safety::digits,
};
use serde::Serialize;

pub const COUNT: usize = 32 * 16 * 1024;

#[derive(Clone, Copy, Debug, Serialize)]
pub struct Tool {
    pub title: &'static str,
    pub verb: &'static str,
    pub units: &'static str,
    pub rate_unit: &'static str,
    pub step: u32,
    pub start: u32,
}

macro_rules! tools {
    ($(($title:literal,$verb:literal,$units:literal,$rate:literal,$step:literal,$start:literal)),+ $(,)?)=>{
        pub const TOOLS:[Tool;32]=[$(Tool{title:$title,verb:$verb,units:$units,rate_unit:$rate,step:$step,start:$start}),+];
    }
}
tools![
    ("App download time", "download", "mb at", "mbps", 5, 5),
    ("Dictation time", "dictate", "words at", "wpm", 10, 60),
    (
        "Tax included in a price",
        "extract tax from",
        "rupees at",
        "percent",
        2,
        1
    ),
    (
        "Pixel width to print size",
        "print",
        "pixels at",
        "dpi",
        30,
        60
    ),
    ("Home screen layout", "arrange", "apps in", "columns", 1, 2),
    ("Audio storage", "store audio", "minutes at", "kbps", 16, 32),
    (
        "Interval timer length",
        "repeat",
        "seconds for",
        "rounds",
        1,
        2
    ),
    (
        "Call budget",
        "budget calls",
        "minutes at",
        "paise per minute",
        10,
        10
    ),
    (
        "Text message segments",
        "segment",
        "characters at",
        "per message",
        10,
        20
    ),
    ("Data allowance", "spread", "gb over", "days", 2, 2),
    (
        "Notes per notebook",
        "file",
        "notes at",
        "per notebook",
        5,
        5
    ),
    ("Screen density", "scale", "dp at", "percent", 10, 50),
    (
        "Voice sample size",
        "record mono",
        "seconds at",
        "khz",
        4,
        8
    ),
    (
        "Security check schedule",
        "review access every",
        "days for",
        "weeks",
        4,
        4
    ),
    (
        "Reading schedule",
        "finish",
        "pages at",
        "pages per day",
        5,
        5
    ),
    ("Photo storage", "store", "photos at", "mb each", 1, 1),
    ("Enlarge label text", "magnify", "mm by", "percent", 25, 25),
    (
        "Unit price comparison",
        "compare",
        "rupees for",
        "grams",
        50,
        50
    ),
    ("Workout rest time", "rest", "seconds between", "sets", 1, 2),
    (
        "Water bottle refills",
        "fill",
        "ml with",
        "ml bottles",
        100,
        100
    ),
    ("Focus blocks", "focus", "minutes in", "minute blocks", 5, 5),
    ("Exam pacing", "pace", "questions in", "minutes", 15, 15),
    (
        "Lesson playback time",
        "watch",
        "minutes at",
        "percent speed",
        10,
        50
    ),
    (
        "Family event budget",
        "host",
        "guests at",
        "rupees each",
        100,
        100
    ),
    (
        "Publishing schedule",
        "schedule",
        "posts at",
        "per week",
        1,
        1
    ),
    (
        "Commute pass break-even",
        "compare pass",
        "rupees against",
        "rupees per ride",
        5,
        5
    ),
    ("Fuel needed", "drive", "km at", "km per litre", 2, 6),
    ("Read-aloud speed", "narrate", "words in", "minutes", 1, 1),
    (
        "Switch scanning time",
        "scan",
        "targets at",
        "ms each",
        100,
        300
    ),
    ("Recipe portions", "portion", "grams for", "people", 1, 2),
    (
        "Break planning",
        "pause every",
        "minutes over",
        "hours",
        1,
        1
    ),
    ("Backup power estimate", "power", "wh at", "watts", 5, 5),
];

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize)]
pub struct Request {
    tool: usize,
    quantity: u32,
    rate: u32,
}

pub fn preset(index: usize) -> Option<Request> {
    let tool = index / (16 * 1024);
    let spec = TOOLS.get(tool)?;
    Some(Request {
        tool,
        quantity: (index % 1024 + 1) as u32,
        rate: spec.start + spec.step * ((index / 1024) % 16) as u32,
    })
}

fn number(raw: &str, digits: usize) -> Option<u32> {
    if raw.len() > digits || raw.starts_with('0') || !raw.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    raw.parse().ok()
}

pub fn parse(text: &str) -> Option<Request> {
    if !(8..=480).contains(&text.len()) {
        return None;
    }
    let cleaned = text.trim().trim_end_matches(['.', '!', '?', '।', '॥']);
    let other;
    let q = if !cleaned.is_ascii()
        || cleaned.contains(',')
        || cleaned.bytes().any(|b| b.is_ascii_uppercase())
    {
        other = ungroup(&digits(&cleaned.to_lowercase()))?;
        &other
    } else {
        cleaned
    };
    if q.contains("gst") || q.contains('%') || q.contains("जीएसटी") {
        let direct=pattern!(r"^extract (?:gst|tax|जीएसटी) from ₹?([1-9][0-9]{0,5})(?: rupees)? at ([1-9][0-9]{0,2}) *(?:percent|%)$").captures(q)
            .or_else(||pattern!(r"^([1-9][0-9]{0,5}) रुपये में शामिल ([1-9][0-9]{0,2}) प्रतिशत जीएसटी निकालो$").captures(q));
        let (qty, rate) = if let Some(c) = direct {
            (number(&c[1], 6)?, number(&c[2], 3)?)
        } else {
            let c=pattern!(r"^extract ([1-9][0-9]{0,2}) *(?:percent|%) gst included in ₹?([1-9][0-9]{0,5})(?: rupees)?$").captures(q)?;
            (number(&c[2], 6)?, number(&c[1], 3)?)
        };
        return Some(Request {
            tool: 2,
            quantity: qty,
            rate,
        });
    }
    let (prefix, rest) = q.split_at(q.find(|c: char| c.is_ascii_digit())?);
    let verb = prefix.strip_suffix(' ')?;
    let tool = TOOLS.iter().position(|t| t.verb == verb)?;
    let spec = &TOOLS[tool];
    let (n, rest) = rest.split_once(' ')?;
    let (rate, unit) = rest
        .strip_prefix(spec.units)?
        .strip_prefix(' ')?
        .split_once(' ')?;
    if unit != spec.rate_unit {
        return None;
    }
    Some(Request {
        tool,
        quantity: number(n, 6)?,
        rate: number(rate, 5)?,
    })
}

fn time(seconds: f64) -> String {
    let total = seconds.ceil() as u64;
    let mut out = Vec::with_capacity(3);
    if total >= 3600 {
        out.push(format!("{}h", total / 3600));
    }
    if !(total / 60).is_multiple_of(60) {
        out.push(format!("{}m", total / 60 % 60));
    }
    if !total.is_multiple_of(60) || out.is_empty() {
        out.push(format!("{}s", total % 60));
    }
    out.join(" ")
}

impl Request {
    pub fn title(self) -> &'static str {
        TOOLS[self.tool].title
    }
    pub fn command(self) -> String {
        let t = TOOLS[self.tool];
        format!(
            "{} {} {} {} {}",
            t.verb, self.quantity, t.units, self.rate, t.rate_unit
        )
    }
    pub fn index(self) -> Option<usize> {
        let t = TOOLS[self.tool];
        let delta = self.rate.checked_sub(t.start)?;
        if self.quantity > 1024 || !delta.is_multiple_of(t.step) || delta / t.step >= 16 {
            return None;
        }
        Some((self.tool * 16 + (delta / t.step) as usize) * 1024 + self.quantity as usize - 1)
    }
    pub fn answer(self) -> String {
        let n = self.quantity;
        let rate = self.rate;
        let (x, y) = (f64::from(n), f64::from(rate));
        let groups = |unit: &str| {
            format!(
                "{} {unit} · {} left after full groups",
                n.div_ceil(rate),
                n % rate
            )
        };
        match self.tool {
            0 => format!("Download time ≈ {} at a steady speed", time(x * 8. / y)),
            1 => format!("Dictation time ≈ {}", time(x * 60. / y)),
            2 => {
                let net = x / (1. + y / 100.);
                format!("Before tax ₹{} · included tax ₹{}", fmt(net), fmt(x - net))
            }
            3 => format!("Print width {} cm", fmt(x / y * 2.54)),
            4 => groups("rows"),
            5 => format!("Audio ≈ {} MB", fmt(x * 60. * y / 8000.)),
            6 => format!("Timer total {} without breaks", time(x * y)),
            7 => format!("Call cost ₹{} before taxes", fmt(x * y / 100.)),
            8 => groups("messages"),
            9 => format!("Daily allowance {} MB", fmt(x * 1000. / y)),
            10 => groups("notebooks"),
            11 => format!("Scaled size {} dp", fmt(x * y / 100.)),
            12 => format!("16-bit mono audio {} kB before headers", fmt(x * y * 2.)),
            13 => {
                let days = rate * 7;
                if days < n {
                    format!("No check within {days} days · first check in {n} days")
                } else {
                    format!(
                        "{} checks after today · {} days from the last check to the end",
                        days / n,
                        days % n
                    )
                }
            }
            14 => {
                let days = n.div_ceil(rate);
                format!(
                    "{days} {} · {} pages on the final day",
                    if days == 1 { "day" } else { "days" },
                    n - (days - 1) * rate
                )
            }
            15 => format!("Photos {} MB", fmt(x * y)),
            16 => format!("Enlarged label {} mm", fmt(x * (1. + y / 100.))),
            17 => format!("₹{} per 100 g", fmt(x * 100. / y)),
            18 => format!("Total rest {}", time(x * (y - 1.))),
            19 => format!("{} full bottles + {} ml", n / rate, n % rate),
            20 => format!("{} full blocks + {} min", n / rate, n % rate),
            21 => format!("{} seconds per question", fmt(y * 60. / x)),
            22 => format!("Playback {}", time(x * 6000. / y)),
            23 => format!("Event budget ₹{}", fmt(x * y)),
            24 => format!("{} full weeks + {} posts", n / rate, n % rate),
            25 => {
                let first = n / rate + 1;
                format!(
                    "Pass first costs less at {first} {} · saves ₹{} then",
                    if first == 1 { "ride" } else { "rides" },
                    first * rate - n
                )
            }
            26 => format!("Fuel estimate {} litres", fmt(x / y)),
            27 => format!("Reading speed {} words per minute", fmt(x / y)),
            28 => format!("One scan cycle {} seconds", fmt(x * y / 1000.)),
            29 => format!("{} g per person", fmt(x / y)),
            30 => format!("{} breaks before the end", (rate * 60).div_ceil(n) - 1),
            31 => format!("Ideal runtime {} before losses", time(x * 3600. / y)),
            _ => unreachable!("private validated domain"),
        }
    }
}
