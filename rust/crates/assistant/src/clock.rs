//! The only source of "now" is the caller's clock. No network time or server timezone.
use crate::{
    Session, catalog, language,
    safety::{digits, normalized, strip_wake},
};
use chrono::{
    DateTime, Datelike, Days, FixedOffset, LocalResult, NaiveDate, NaiveDateTime, NaiveTime,
    TimeZone, Timelike, Utc,
};
use chrono_tz::Tz;

pub(crate) struct Clock {
    pub utc: DateTime<Utc>,
    pub local: NaiveDateTime,
    offset: FixedOffset,
    zone: Option<Tz>,
}
impl Clock {
    pub fn new(s: &Session) -> Option<Self> {
        if !(-840..=840).contains(&s.utc_offset_minutes) {
            return None;
        }
        let utc = DateTime::from_timestamp_millis(s.now_ms)?;
        if !(1..=9998).contains(&utc.year()) {
            return None;
        }
        let offset = FixedOffset::east_opt(s.utc_offset_minutes * 60)?;
        let local = match s.zone {
            Some(zone) => utc.with_timezone(&zone).naive_local(),
            None => utc.with_timezone(&offset).naive_local(),
        };
        Some(Self {
            utc,
            local,
            offset,
            zone: s.zone,
        })
    }
    pub fn date(&self) -> NaiveDate {
        self.local.date()
    }
    /// Reject ambiguous or nonexistent civil times. Never silently pick an offset in a fold.
    pub fn instant(&self, date: NaiveDate, minute: u16) -> Option<i64> {
        let local = date.and_hms_opt(u32::from(minute / 60), u32::from(minute % 60), 0)?;
        let value = match self.zone {
            Some(zone) => zone
                .from_local_datetime(&local)
                .single()?
                .timestamp_millis(),
            None => self
                .offset
                .from_local_datetime(&local)
                .single()?
                .timestamp_millis(),
        };
        Some(value)
    }
    pub fn due(&self, date: NaiveDate, minute: u16) -> Option<i64> {
        self.instant(date, minute)
            .filter(|value| *value > self.utc.timestamp_millis())
    }
}

fn zone(city: &str) -> Option<Tz> {
    Some(match city {
        "london" => chrono_tz::Europe::London,
        "new york" | "nyc" => chrono_tz::America::New_York,
        "dubai" => chrono_tz::Asia::Dubai,
        "tokyo" => chrono_tz::Asia::Tokyo,
        "singapore" => chrono_tz::Asia::Singapore,
        "india" | "ist" | "delhi" | "kolkata" | "mumbai" => chrono_tz::Asia::Kolkata,
        "utc" => chrono_tz::UTC,
        _ => return None,
    })
}

fn display(place: &str, at: NaiveDateTime) -> String {
    let label = match place {
        "ist" | "utc" | "nyc" => place.to_uppercase(),
        "new york" => "New York".into(),
        _ => {
            let mut s = place.to_owned();
            if let Some(prefix) = s.get_mut(..1) {
                prefix.make_ascii_uppercase();
            }
            s
        }
    };
    format!("{label} {}", at.format("%H:%M · %Y-%m-%d"))
}
pub(crate) fn hour(h: u32, m: u32, suffix: &str) -> Option<NaiveTime> {
    let h = match suffix {
        "" => h,
        "am" if (1..=12).contains(&h) => h % 12,
        "pm" if (1..=12).contains(&h) => h % 12 + 12,
        _ => return None,
    };
    NaiveTime::from_hms_opt(h, m, 0)
}
pub(crate) fn minute(raw: &str) -> Option<u16> {
    let m = pattern!(
        r"^(?:(subah|shaam|सुबह|शाम|সকাল|সন্ধ্যা) )?([0-9]{1,2})(?::([0-9]{2}))? ?(am|pm|a m|p m)?$"
    )
    .captures(raw)?;
    let suffix = match (m.get(1).map(|s| s.as_str()), m.get(4).map(|s| s.as_str())) {
        (Some(_), Some(_)) => return None,
        (Some("shaam" | "शाम" | "সন্ধ্যা"), _) | (None, Some("pm" | "p m")) => {
            "pm"
        }
        (Some(_), _) | (None, Some(_)) => "am",
        _ => "",
    };
    let time = hour(
        m[2].parse().ok()?,
        m.get(3).map_or(Some(0), |s| s.as_str().parse().ok())?,
        suffix,
    )?;
    Some((time.hour() * 60 + time.minute()) as u16)
}

pub(crate) const DAYS: [&str; 7] = [
    "Monday",
    "Tuesday",
    "Wednesday",
    "Thursday",
    "Friday",
    "Saturday",
    "Sunday",
];
pub(crate) fn weekday(word: &str) -> Option<u8> {
    [
        "monday mon somvar somvaar सोमवार সোমবার",
        "tuesday tue tues mangalvar mangalvaar मंगलवार মঙ্গলবার",
        "wednesday wed budhvar budhvaar बुधवार বুধবার",
        "thursday thu thurs guruwar guruvar गुरुवार বৃহস্পতিবার",
        "friday fri shukravar shukravaar शुक्रवार শুক্রবার",
        "saturday sat shanivar shanivaar शनिवार শনিবার",
        "sunday sun ravivar ravivaar रविवार রবিবার",
    ]
    .iter()
    .position(|line| line.split(' ').any(|alias| alias == word))
    .map(|i| i as u8)
}
pub(crate) fn appointment(clock: &Clock, day: Option<&str>, time: u16) -> Option<i64> {
    let today = clock.date();
    let (distance, repeat) = match day {
        Some("today") => (0, 0),
        Some("tomorrow") => (1, 0),
        None => (0, 1),
        Some(label) => (
            (u64::from(weekday(label)?) + 7 - u64::from(today.weekday().num_days_from_monday()))
                % 7,
            7,
        ),
    };
    let date = today.checked_add_days(Days::new(distance))?;
    let already_passed = time <= ((clock.local.hour() * 60 + clock.local.minute()) as u16);
    if distance == 0 && already_passed && repeat > 0 {
        return clock.due(date.checked_add_days(Days::new(repeat))?, time);
    }
    clock.due(date, time)
}

fn world(q: &str, clock: &Clock) -> Option<String> {
    if let Some(m) =
        pattern!(r"^(?:how many )?days (?:until|till|to) ([0-9]{4}-[0-9]{2}-[0-9]{2})$").captures(q)
    {
        let Ok(date) = m[1].parse::<NaiveDate>() else {
            return Some("Check the calendar date.".into());
        };
        let days = (date - clock.date()).num_days();
        let unit = if days.abs() == 1 { "day" } else { "days" };
        return Some(match days.cmp(&0) {
            std::cmp::Ordering::Greater => format!("{days} {unit} until {date}"),
            std::cmp::Ordering::Less => format!("{date} was {} {unit} ago", -days),
            std::cmp::Ordering::Equal => format!("{date} is today"),
        });
    }
    if let Some(m) =
        pattern!(r"^(?:what |the )?(?:current )?time(?: is it| it is)? (?:in |at )?([a-z ]+)$")
            .captures(q)
        && let Some(tz) = zone(&m[1])
    {
        return Some(display(&m[1], clock.utc.with_timezone(&tz).naive_local()));
    }
    let m=pattern!(r"^(?:convert )?([0-9]{1,2}(?::[0-9]{2})? *(?:am|pm)?) ([a-z ]+?)(?: time)? (?:in|to) ([a-z ]+?)(?: time)?(?: on ([0-9]{4}-[0-9]{2}-[0-9]{2}))?$").captures(q)?;
    let source = zone(&m[2])?;
    let dest = zone(&m[3])?;
    let Some(minutes) = minute(m[1].trim()) else {
        return Some("Check the clock time.".into());
    };
    let date = match m.get(4) {
        Some(date) => match date.as_str().parse::<NaiveDate>() {
            Ok(d) => d,
            Err(_) => return Some("Check the calendar date.".into()),
        },
        None => clock.utc.with_timezone(&source).date_naive(),
    };
    let start = date.and_hms_opt((minutes / 60).into(), (minutes % 60).into(), 0)?;
    Some(match source.from_local_datetime(&start) {
        LocalResult::None => "The clocks skip that time. Choose another time.".into(),
        LocalResult::Ambiguous(_, _) => "That hour occurs twice. Give the time in UTC.".into(),
        LocalResult::Single(instant) => format!(
            "{} → {}",
            display(&m[2], start),
            display(&m[3], instant.with_timezone(&dest).naive_local())
        ),
    })
}

fn time_text(stamp: NaiveDateTime, language: &str, spoken: &str) -> String {
    let h = stamp.hour();
    let hour = (h + 11) % 12 + 1;
    let min = stamp.minute();
    let time = format!("{hour}:{min:02}");
    let meridian = if h < 12 { "AM" } else { "PM" };
    let day_part = match h {
        5..=11 => 0,
        12..=15 => 1,
        16..=19 => 2,
        _ => 3,
    };
    match language.split('-').next().unwrap_or("") {
        "ta" => format!(
            "இப்போது {} {time}.",
            ["காலை", "மதியம்", "மாலை", "இரவு"][day_part]
        ),
        "te" => format!(
            "ఇప్పుడు {} {time}.",
            ["ఉదయం", "మధ్యాహ్నం", "సాయంత్రం", "రాత్రి"][day_part]
        ),
        "kn" => format!(
            "ಈಗ {} {time} ಆಗಿದೆ.",
            ["ಬೆಳಿಗ್ಗೆ", "ಮಧ್ಯಾಹ್ನ", "ಸಂಜೆ", "ರಾತ್ರಿ"][day_part]
        ),
        "ml" => format!(
            "ഇപ്പോൾ {} {time} ആണ്.",
            ["രാവിലെ", "ഉച്ചയ്ക്ക്", "വൈകുന്നേരം", "രാത്രി"][day_part]
        ),
        "mr" => format!(
            "आता {} {time} वाजले आहेत.",
            ["सकाळचे", "दुपारचे", "संध्याकाळचे", "रात्रीचे"][day_part]
        ),
        "pa" => format!("ਹੁਣ {time} {meridian} ਹੈ।"),
        "gu" => format!(
            "અત્યારે {} {time} થયા છે.",
            ["સવારના", "બપોરના", "સાંજના", "રાતના"][day_part]
        ),
        "od" | "or" => format!(
            "ବର୍ତ୍ତମାନ {} {time}।",
            ["ସକାଳ", "ଅପରାହ୍ନ", "ସନ୍ଧ୍ୟା", "ରାତି"][day_part]
        ),
        "ur" => format!(
            "اب {} کے {time} ہیں۔",
            ["صبح", "دوپہر", "شام", "رات"][day_part]
        ),
        "bn" => {
            let part = match h {
                5..=11 => "সকাল",
                12..=15 => "দুপুর",
                16..=17 => "বিকেল",
                18..=19 => "সন্ধ্যা",
                _ => "রাত",
            };
            if min == 0 {
                format!("এখন {part} {hour}টা।")
            } else {
                format!("এখন {part} {hour}টা {min} মিনিট।")
            }
        }
        "hi" if spoken.is_ascii()
            && ["baj", "bata", "kya", "abhi"]
                .iter()
                .any(|x| spoken.contains(x)) =>
        {
            format!("Abhi {time} {meridian} hai.")
        }
        "hi" => format!(
            "अभी {} के {time} बजे हैं।",
            ["सुबह", "दोपहर", "शाम", "रात"][day_part]
        ),
        _ => format!("It’s {time} {meridian}."),
    }
}

fn date_text(stamp: NaiveDate, language: &str) -> String {
    match language.split('-').next().unwrap_or("") {
        "hi" => format!("आज {stamp} है।"),
        "bn" => format!("আজ {stamp}।"),
        "mr" => format!("आजची तारीख {stamp}."),
        "ta" => format!("இன்று {stamp}."),
        "te" => format!("ఈరోజు {stamp}."),
        "kn" => format!("ಇಂದು {stamp}."),
        "ml" => format!("ഇന്ന് {stamp}."),
        "pa" => format!("ਅੱਜ {stamp}।"),
        "gu" => format!("આજે {stamp}."),
        "od" | "or" => format!("ଆଜି {stamp}।"),
        "ur" => format!("آج {stamp} ہے۔"),
        _ => format!("Today is {}.", stamp.format("%A, %-d %B %Y")),
    }
}

/// Accept clock questions as complete requests only. Unrecognized cities cannot fall back to local time.
pub fn answer(text: &str, session: &Session, preferred: &str) -> Option<String> {
    if text.chars().count() > 150 {
        return None;
    }
    let clock = Clock::new(session)?;
    let payload = strip_wake(text).trim_end_matches(['?', '!', '.', '।', '॥', '؟', '،', '۔']);
    let raw = normalized(&digits(payload).replace([',', '،'], " "));
    let q=pattern!(r"^(?:(?:can|could|would|will) you (?:please )?|please |kindly |just |zara |ज़रा |जरा |कृपया )?(?:tell me |show me |give me |let me know |do you know )?").replace(&raw,"");
    let q =
        pattern!(r"(?: right now| now| please| for me| here| at the moment| on my phone){1,3}$")
            .replace(&q, "");
    let language = language::reply_language(payload, preferred);
    let q = if language::explicit(&q).is_some() {
        q.rsplit_once(" in ").map_or(&*q, |(a, _)| a)
    } else {
        &q
    };
    if let Some(result) = world(q, &clock) {
        return Some(result);
    }
    let q = catalog::canonical(q);
    if q == "date" {
        return Some(date_text(clock.date(), &language));
    }
    if pattern!(r"^(?:what(?:'s|s| is) )?(?:the )?(?:current )?(?:time and date|date and time)(?: is it| it is| today)?$").is_match(q)
        || matches!(q,"what time and date is it"|"what date and time is it"){
        return Some(format!("{} {}",date_text(clock.date(),&language),time_text(clock.local,&language,&raw)));
    }
    let time = pattern!(
        r"^(?:abhi )?(?:what time (?:is it|it is|is it there|is this|is now|it is there|it is currently|is it currently)|what time|what(?:'s|s| is) (?:the )?(?:current |local |exact |present )?time(?: is it| it is)?|(?:the )?(?:current |local |exact |present )?time|time (?:please|bata(?:o| do)|kya (?:hai|hua|hua hai))|kitn[ae] (?:time hua|baj[ae] (?:hain?|hua)|baj rahe (?:hain?|hai)))$"
    );
    if time.is_match(q) {
        return Some(time_text(clock.local, &language, &raw));
    }
    if let Some((prefix, city)) = q.rsplit_once(" in ")
        && time.is_match(prefix)
    {
        return Some(display(
            city,
            clock.utc.with_timezone(&zone(city)?).naive_local(),
        ));
    }
    None
}
