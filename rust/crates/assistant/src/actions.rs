//! Closed, platform-neutral proposal vocabulary. No I/O or dispatch capability in this module.
use crate::{
    Action, Session, Settings, catalog,
    clock::{self, Clock},
    goals::Scenario,
    router::Step,
    safety::{digits, safe_label},
};

fn nav(route: &str) -> Step {
    Step::proposal(
        "Open this section in Goldy.",
        Action::Navigate {
            route: route.into(),
        },
    )
}

pub fn navigation(q: &str) -> Option<Step> {
    let route = match q {
        "goldy home" | "open goldy home" | "ask goldy" => "home",
        "open goals" | "my goals" | "show goals" | "open life" | "लक्ष्य दिखाओ" => {
            "goals"
        }
        "open coach" | "open goal coach" => "sheet:coach",
        "open routines" | "show routines" | "open reminders" => "sheet:routines",
        "open voice" | "voice settings" | "open voice settings" => "voice",
        "open voice setup" | "set up my voice" | "my voice" | "test my voice" => "voice:setup",
        "open permissions" | "setup permissions" => "voice:access",
        "open cursor settings" | "open goldy cursor" => "voice:cursor",
        "open profile" | "my profile" => "profile",
        "open books" | "read more books" | "my books" => "life:books",
        "open gym" | "hit the gym" | "fitness" => "life:gym",
        "open money" | "open savings" | "save more money" => "life:money",
        "open skills" | "learn a new skill" => "life:skills",
        "open focus" | "stop procrastinating" => "life:focus",
        "open family" | "call family more" | "my family" => "family",
        "open my posts" | "open posts" | "post more online" => "post",
        "change language" | "choose language" | "open languages" | "open language picker" => {
            "sheet:lang"
        }
        "open emergency card" => "sheet:travel",
        "open phrasebook" => "sheet:phrases",
        "open study library" | "open learning library" => "sheet:discover",
        "show my study plan" => "sheet:study_week",
        "app shortcuts" | "open app shortcuts" | "show my apps" | "show app tools" => "sheet:apps",
        "my streaks"
        | "show my streaks"
        | "open streaks"
        | "snapchat streaks"
        | "open snapchat streaks" => "sheet:streaks",
        "important notifications"
        | "read important notifications"
        | "check notifications"
        | "check my notifications"
        | "read my important updates"
        | "my important updates"
        | "read important updates"
        | "important updates"
        | "read my important notifications"
        | "read my important alerts"
        | "important alerts"
        | "important alerts sunao"
        | "ज़रूरी अपडेट सुनाओ"
        | "जरूरी अपडेट सुनाओ"
        | "জরুরি আপডেট বলো"
        | "முக்கிய அறிவிப்புகள்"
        | "ముఖ్యమైన నోటిఫికేషన్లు" => "sheet:brief_say",
        "set up my week" | "open goal setup" | "help me set goals" => "sheet:goal",
        _ => return None,
    };
    Some(nav(route))
}

pub fn settings(value: &mut Settings, q: &str) -> Result<Option<Step>, &'static str> {
    let dark = match q {
        "white mode"
        | "light mode"
        | "switch to white mode"
        | "switch to light mode"
        | "paper mode"
        | "day mode"
        | "white theme" => false,
        "dark mode"
        | "black mode"
        | "switch to black mode"
        | "switch to dark mode"
        | "night mode"
        | "obsidian mode"
        | "black theme" => true,
        "toggle theme" | "invert theme" | "flip theme" | "switch theme" => !value.dark_mode,
        _ => {
            let Some(name) = q
                .strip_prefix("set language to ")
                .or_else(|| q.strip_prefix("change language to "))
            else {
                return Ok(None);
            };
            let option = catalog::languages()
                .iter()
                .find(|item| {
                    item.id.eq_ignore_ascii_case(name)
                        || item.native.to_lowercase() == name
                        || item.name.to_lowercase() == name
                })
                .ok_or("Choose a language from the list.")?;
            value.language = option.id.into();
            return Ok(Some(Step::message(format!(
                "Language · {}.",
                option.native
            ))));
        }
    };
    value.dark_mode = dark;
    Ok(Some(Step::message(if dark {
        "Dark mode."
    } else {
        "Light mode."
    })))
}

pub fn devices(q: &str) -> Option<Step> {
    let operation = match q {
        "torch on" | "flashlight on" | "turn on torch" | "turn on flashlight" => "torch_on",
        "torch off" | "flashlight off" | "turn off torch" | "turn off flashlight" => "torch_off",
        "open camera" | "camera" | "open my camera" => "camera",
        "open video camera" | "video camera" => "video_camera",
        "open qr scanner" | "scan qr" | "scan a qr code" => "qr_scanner",
        "battery" | "battery status" | "battery percentage" | "how much battery" => "battery",
        "storage" | "storage space" | "available storage" | "how much storage is left" => "storage",
        "memory" | "ram" | "available ram" => "memory",
        "network status" | "wifi status" => "network_status",
        "media play" | "resume music" | "play music" | "resume playback" => "media_play",
        "media pause" | "pause music" | "pause playback" | "pause video" => "media_pause",
        "next song" | "next track" => "media_next",
        "previous song" | "previous track" => "media_previous",
        "vibrate" | "vibrate mode" | "switch to vibrate" => "vibrate_mode",
        "ring mode" | "ringer on" | "turn on ringer" => "ring_mode",
        "turn on do not disturb"
        | "enable do not disturb"
        | "enable dnd"
        | "turn on dnd"
        | "do not disturb"
        | "open dnd settings" => "dnd_settings",
        "open settings" | "phone settings" => "settings",
        "open wifi settings" | "wifi settings" | "open wi-fi settings" => "wifi_settings",
        "open bluetooth settings" | "bluetooth settings" => "bluetooth_settings",
        "open display settings" | "display settings" | "open font size settings" => {
            "display_settings"
        }
        "open date and time settings" | "open date and time" => "date_time_settings",
        "open alarms" | "show alarms" | "my alarms" => "alarms",
        "go back" | "back" => "back",
        "go home" => "home",
        "recents" | "open recents" => "recents",
        _ => return None,
    };
    Some(Step::proposal(
        "Check this request on your device.",
        Action::Device {
            operation: operation.into(),
        },
    ))
}

/// Never interpret a substring, arbitrary extension, or contact name as a telephone number.
pub fn dial_number(input: &str) -> Option<String> {
    if input.chars().count() > 48 {
        return None;
    }
    let mut target = String::new();
    for c in digits(input).chars() {
        match c {
            '0'..='9' => target.push(c),
            '+' if target.is_empty() => target.push(c),
            ' ' | '.' | '(' | ')' | '-' => {}
            _ => return None,
        }
    }
    let plain = target.strip_prefix('+').unwrap_or(&target);
    let simple = plain.trim_start_matches('0');
    let short = simple
        .strip_prefix("91")
        .filter(|_| simple.len() >= 5)
        .unwrap_or(simple);
    if matches!(short, "100" | "101" | "102" | "108" | "112" | "911") {
        return Some(short.into());
    }
    (6..=15).contains(&plain.len()).then_some(target)
}

pub fn clock_intent(q: &str) -> Result<Option<Step>, &'static str> {
    if let Some(m)=pattern!(r"^(?:(?:set|start) (?:a )?)?timer(?: for)? ([0-9]{1,6}) *(seconds?|secs?|minutes?|mins?|hours?|hrs?)$").captures(q){
        let mult=if m[2].starts_with('h'){3600}else if m[2].starts_with('m'){60}else{1};
        let seconds=m[1].parse::<u32>().ok().and_then(|n|n.checked_mul(mult)).filter(|n|(1..=86400).contains(n)).ok_or("Choose a timer from one second to 24 hours.")?;
        return Ok(Some(Step::proposal("Review this timer on your device.",Action::Timer{seconds})));
    }
    if let Some(m) =
        pattern!(r"^(?:set (?:an )?alarm(?: for| at)?|wake me up(?: at)?) (.+)$").captures(q)
    {
        let time = clock::minute(&m[1]).ok_or("Check the alarm time.")?;
        return Ok(Some(Step::proposal(
            "Review this alarm on your device.",
            Action::Alarm {
                hour: (time / 60) as u8,
                minute: (time % 60) as u8,
            },
        )));
    }
    Ok(None)
}

pub fn reminder(raw: &str, clock: &Clock, session: &Session) -> Result<Option<Step>, &'static str> {
    let confirmation = "Review the reminder before setting it.";
    let error = "Check the reminder time and try again.";
    if let Some(scenario) = Scenario::parse(raw) {
        return Ok(Some(Step::proposal(
            confirmation,
            scenario.reminder(session).ok_or(error)?,
        )));
    }
    let Some(m) = pattern!(r"(?i)^(?:remind me(?: to)?|set a reminder to) (.+)$").captures(raw)
    else {
        return Ok(None);
    };
    let text = digits(&m[1]);
    let (title,due_ms)=if let Some(c)=pattern!(r"(?i)^(.+?) in ([0-9]{1,6}) *(mins?|minutes?|hrs?|hours?)$").captures(&text){
        let amount=c[2].parse::<i64>().ok().filter(|v|*v>0).ok_or(error)?;
        let seconds=amount * if c[3].to_lowercase().starts_with('h'){3600}else{60};
        if seconds>7*86400 {return Err(error);}
        let due=clock.utc.timestamp_millis().checked_add(seconds*1000).ok_or(error)?;
        (c[1].to_owned(),due)
    }else if let Some(c)=pattern!(r"(?i)^(.+?)(?: (?:on )?(today|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday))? at (.+)$").captures(&text){
        let time=clock::minute(&c[3].to_lowercase()).ok_or(error)?;
        let day=c.get(2).map(|v|v.as_str().to_lowercase());
        let due=clock::appointment(clock,day.as_deref(),time).ok_or(error)?;
        (c[1].to_owned(),due)
    }else{return Err(error);};
    if !safe_label(&title,120) || pattern!(r"(?i)\b(?:at|tomorrow|tonight|today|every|daily|weekly|yesterday|morning|evening|next|in [0-9])\b").is_match(&title){
        return Err("Use a non-private title and one future time.");
    }
    Ok(Some(Step::proposal(
        confirmation,
        Action::Reminder { title, due_ms },
    )))
}

pub fn literal(raw: &str) -> Result<Option<Step>, &'static str> {
    let Some(m)=pattern!(r"(?i)^(type(?: for me)?|write|dictate|enter text|add text|likho|take a note|make a note|note|draft(?: a)? greeting|draft(?: a)? post|draft(?: a)? message) (.+)$").captures(raw) else{return Ok(None)};
    let title = if m[1].to_lowercase().contains("note") {
        "Note"
    } else {
        "Draft"
    };
    let text = m[2].trim();
    // Preserve command-like wording as inert text. A draft has no execution authority.
    if text.is_empty()
        || text.chars().count() > 512
        || text.chars().filter(|c| c.is_numeric()).count() >= 4
        || crate::sensitive_label(text)
        || crate::redact_otp(text) != text
    {
        return Err("Use a short draft without private details.");
    }
    Ok(Some(Step::proposal(
        "Draft ready for review. Nothing sent.",
        Action::Preview {
            title: title.into(),
            text: text.into(),
        },
    )))
}

pub fn app_request(q: &str) -> Result<Option<Step>, &'static str> {
    let part = q
        .strip_prefix("open ")
        .or_else(|| q.strip_prefix("launch "))
        .or_else(|| q.strip_suffix(" kholo"));
    if part.is_none() && q.chars().count() < 3 {
        return Ok(None);
    }
    let Some(entry) = catalog::app(part.unwrap_or(q)) else {
        return if part.is_some() {
            Err("Which installed app do you want?")
        } else {
            Ok(None)
        };
    };
    Ok(Some(Step::proposal(
        format!("Open {} on your device.", entry.name),
        Action::OpenApp {
            package: entry.package.into(),
            name: entry.name.into(),
        },
    )))
}

pub fn single(raw: &str, q: &str) -> Result<Option<Step>, &'static str> {
    if let Some(step) = literal(raw)? {
        return Ok(Some(step));
    }
    if let Some(proposal) = catalog::study_command(q) {
        return Ok(Some(Step::proposal(
            "Review this study resource.",
            proposal,
        )));
    }
    if let Some(target) = q
        .strip_prefix("call ")
        .or_else(|| q.strip_prefix("dial "))
        .or_else(|| q.strip_prefix("phone "))
        .or_else(|| matches!(q, "emergency" | "emergency dialer" | "sos").then_some("112"))
    {
        let number = dial_number(target).ok_or("Give one complete number or use your contacts.")?;
        return Ok(Some(Step::proposal(
            "Review the number in your dialer. You place the call.",
            Action::Dial { number },
        )));
    }
    if let Some(m)=pattern!(r"(?i)^(?:search (youtube|google|maps|play store)(?: for)?|open (youtube) and (?:find|search|play|watch)|navigate to|directions to) (.+)$").captures(raw){
        if !crate::shortcuts::safe(&m[3],145){return Err("Use a short search without private details.");}
        let provider=m.get(1).or_else(||m.get(2)).map_or("maps",|v|v.as_str());
        return Ok(Some(Step::proposal("Review this search before opening it.",Action::Search{provider:provider.to_lowercase(),query:m[3].into()})));
    }
    if matches!(
        q,
        "where is test my voice" | "show me how to teach hey goldy" | "how do i teach hey goldy"
    ) {
        return Ok(Some(Step::message(if q.contains("teach") {
            "Open Voice, then My voice. Complete voice setup first. In Hands-free, teach the two wake samples yourself."
        } else {
            "Open Voice, then My voice and choose Test my voice. Tap Start check when ready."
        })));
    }
    if matches!(q, "read this screen" | "explain this sentence") {
        return Ok(Some(Step::message(
            "Select the text you want help with and share only that sentence.",
        )));
    }
    if matches!(
        q,
        "where do i make the letters bigger" | "how do i make text bigger"
    ) {
        return Ok(Some(Step::message(
            "Open Settings, then Display. Choose Font size and adjust the sample.",
        )));
    }
    if matches!(
        q,
        "what do you see" | "what am i looking at" | "what is this"
    ) {
        return Ok(Some(Step::message(
            "Open Camera and review what you want to share first.",
        )));
    }
    app_request(q)
}
