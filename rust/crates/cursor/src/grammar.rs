use crate::{Label, safety};
use regex::Regex;
use serde::{Deserialize, Serialize};
use std::sync::LazyLock;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Direction {
    Left,
    Right,
    Up,
    Down,
}
impl Direction {
    pub const fn delta(self) -> (i8, i8) {
        match self {
            Self::Left => (-1, 0),
            Self::Right => (1, 0),
            Self::Up => (0, -1),
            Self::Down => (0, 1),
        }
    }
}
#[derive(Debug, Default, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Mark {
    #[default]
    None,
    Circle,
    Box,
    Arrow,
    Swipe,
    Note,
    White,
}

/// Only the closed vocabulary can name a control. An edit's text is a literal payload.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "kind", rename_all = "snake_case", deny_unknown_fields)]
pub enum Command {
    Show,
    Hide,
    Yield,
    Stop,
    Grid,
    Explain,
    Options,
    Freeze,
    Slower,
    FontHelp,
    Activate,
    OpenResult,
    Undo,
    Redo,
    SearchNow,
    Unsupported,
    Blocked,
    Point {
        label: Label,
    },
    Direct {
        label: Label,
    },
    Move {
        direction: Direction,
    },
    Motion {
        x: i8,
        y: i8,
        dp: i16,
        continuous: bool,
    },
    Position {
        x: u8,
        y: u8,
    },
    Pick {
        ordinal: i8,
        role: Option<Label>,
    },
    Cycle {
        delta: i8,
    },
    Annotate {
        mark: Mark,
    },
    Edit {
        text: String,
        replace: bool,
    },
    Scroll {
        forward: bool,
    },
}

static WAKE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(concat!(
    r"(?i)^(?:(?:ah|um|uh|hmm|please) )?(?:",
    r"(?:(?:hey|hi|hello|ok|okay|oh|yo|suno|arre|are|he|a|eh) )?(?:goldy ji|goldy|goldie|goldi|goldee|goaldy|gouldy|coldy|coldie|godi|gold e)|hey (?:gold|goody|goli|goldilocks)|(?:ok|okay) gold|",
    r"(?:(?:हे|हाय|ओके|अरे|ए|सुनो|हेलो|हैलो|ऐ|हॅलो|hey) )?(?:गोल्डी जी|गोल्डी|गोल्दि|गोलडी|गोल्ड़ी|गोल्डि)|हे goldy|",
    r"(?:(?:হে|হাই|হ্যালো|এই|এ|হেই|ও|অ’|hey) )?(?:গোল্ডি|গল্ডি|গোল্ডী)|হে goldy|",
    r"(?:(?:ஹே|ஹாய்|ஹலோ|hey) )?(?:கோல்டி|கோல்டீ)|(?:(?:హే|హాయ్|హలో|hey) )?(?:గోల్డీ|గోల్డి)|",
    r"(?:(?:ಹೇ|ಹಾಯ್|hey) )?(?:ಗೋಲ್ಡಿ|ಗೋಲ್ಡೀ)|(?:(?:ഹേ|ഹായ്|hey) )?(?:ഗോൾഡി|ഗോൾഡീ)|",
    r"(?:(?:હે|હાય|હેલો|hey) )?ગોલ્ડી|(?:(?:ਹੇ|ਹੈਲੋ|hey) )?(?:ਗੋਲਡੀ|ਗੋਲਡਿ)|",
    r"(?:(?:ହେ|hey) )?(?:ଗୋଲ୍ଡି|ଗୋଲ୍ଡୀ)|(?:(?:ہیلو|ارے|ہے|ہی|hey) )?گولڈی",
    r")(?:[\s,:.!?—–।॥؟،۔…]+|$)"
)).unwrap()
});
static POLITE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)^(?:(?:can|could|would|will) you )?(?:please |kindly |just )?").unwrap()
});
static STOP: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(concat!(
    r"(?:^|[\s.,!?।॥:—–-])(?:goldy stop|stop goldy|goldie stop|stop goldie|goldi stop|goldy ruk|ruko goldy|stop listening|shut up goldy|cancel goldy|",
    r"गोल्डी रुको|गोल्डी बंद|গোল্ডি থামো|turn off always listen|disable always listen|band karo listening|listening band karo|goldy turn off mic|stop the microphone)(?:$|[\s.,!?।॥:—–-])"
)).unwrap()
});
static PICK: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
    r"^(?:(?:choose|show me|select|pick|number|option|cell|grid) )?(?:the )?(first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|last|[1-9])(?: (one|button|result|visible result|visible item|item))?(?: instead)?$").unwrap()
});
static MOVE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^(?:(?:move|go) )?(?:a little |slightly |one |cursor )?(left|right|up|down)$")
        .unwrap()
});
static MOTION: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
    r"^(?:(move|keep moving|cursor|fine tune) )?(?:a (little|lot) )?(?:([0-9]{1,3}) (?:points |pixels |dp )?)?(up left|up right|down left|down right|left|right|up|down)(?: ([0-9]{1,3}) ?(?:points|pixels|dp)?)?$").unwrap()
});
static LITERAL: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)^(type|insert|append|replace it with) (.+)$").unwrap());
static POINT: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
    r"^(?:point (?:to|at)|show me where|where is|highlight|cursor (?:to|on)|पॉइंट टू|दिखाओ|দেখাও) (?:the )?(.+)$").unwrap()
});
static TAP: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^(?:tap|click|press|select|hit) (?:on )?(?:the )?(.+)$").unwrap()
});

fn digit(c: char) -> char {
    // Decimal scripts supported by Goldy, including Urdu and East Arabic numerals.
    for zero in ['०', '০', '੦', '૦', '୦', '௦', '౦', '೦', '൦', '٠', '۰', '０'] {
        if let Some(n @ 0..=9) = (c as u32).checked_sub(zero as u32) {
            return char::from(b'0' + n as u8);
        }
    }
    c
}

pub(crate) fn payload(text: &str) -> String {
    let clean = text.split_whitespace().collect::<Vec<_>>().join(" ");
    let rest = WAKE.replace(&clean, "");
    POLITE
        .replace(&rest, "")
        .trim_end_matches(['.', '?', '!', '।', '॥', '؟', '،', '۔', '…', ' '])
        .to_owned()
}

fn is_stop(full: &str, q: &str) -> bool {
    STOP.is_match(&full.to_lowercase())
        || matches!(
            q,
            "stop"
                | "stop it"
                | "stop now"
                | "ruko"
                | "bas"
                | "থামো"
                | "रुको"
                | "நிறுத்து"
                | "ఆపు"
                | "थांब"
                | "રોકો"
                | "ನಿಲ್ಲಿಸು"
                | "നിർത്തൂ"
                | "ਰੁਕੋ"
                | "ଅଟକ"
                | "रुक जाओ"
                | "बस करो"
                | "बस"
                | "थांबा"
                | "বন্ধ করো"
                | "থামুন"
                | "থামা"
                | "நிறுத்துங்கள்"
                | "ఆపండి"
                | "ನಿಲ್ಲಿಸಿ"
                | "നിർത്തുക"
                | "બંધ કરો"
                | "ਰੁਕ ਜਾਓ"
                | "ବନ୍ଦ କର"
                | "رک جاؤ"
                | "بس"
                | "ruk jao"
                | "bas karo"
        )
}

/// Parse only a complete utterance. The caller supplies the active-session bit, never screen text.
pub fn parse(text: &str, active: bool) -> Option<Command> {
    use Command::*;
    if safety::malformed(text) {
        // Malayalam spelling may require ZWNJ after a virama. Honor that exact
        // visual-only command without normalizing arbitrary invisible input.
        if text.len() <= 8192 && text.contains("കഴ്‌സർ") {
            let ordinary = text.replace("കഴ്‌സർ", "കഴ്സർ");
            if !safety::malformed(&ordinary) && payload(&ordinary) == "കഴ്സർ കാണിക്കൂ"
            {
                return Some(Show);
            }
        }
        return Some(Blocked);
    }
    let raw = payload(text);
    let normalized = raw.to_lowercase().replace('’', "'");
    let q = normalized.strip_suffix(" please").unwrap_or(&normalized);
    if is_stop(text, q) {
        return Some(Stop);
    }
    if q.is_empty() {
        return None;
    }
    if active && let Some(parts) = LITERAL.captures(&raw) {
        let content = &parts[2];
        return Some(if !safety::safe_draft(content) {
            Blocked
        } else {
            Edit {
                text: content.to_owned(),
                replace: parts[1].eq_ignore_ascii_case("replace it with"),
            }
        });
    }
    // Check the original case before folding Android identifiers such as passwordField.
    if (POINT.is_match(q) || TAP.is_match(q)) && safety::sensitive(&raw) {
        return Some(Blocked);
    }
    let standalone = match q {
        "show cursor"
        | "show the cursor"
        | "show my cursor"
        | "show the pointer"
        | "show pointer"
        | "cursor dikhao"
        | "कर्सर दिखाओ"
        | "কার্সর দেখাও"
        | "कर्सर दाखवा"
        | "கர்சரைக் காட்டு"
        | "కర్సర్ చూపించు"
        | "કર્સર બતાવો"
        | "ಕರ್ಸರ್ ತೋರಿಸು"
        | "കഴ്സർ കാണിക്കൂ"
        | "ਕਰਸਰ ਵਿਖਾਓ"
        | "କର୍ସର ଦେଖାଅ"
        | "کرسر دکھاؤ" => Show,
        "hide cursor" | "hide the cursor" | "hide the pointer" | "dismiss cursor" => Hide,
        "i'll take over"
        | "ill take over"
        | "i will take over"
        | "let me take over"
        | "take over"
        | "cancel cursor"
        | "मैं कर लूंगा"
        | "मैं कर लूँगी"
        | "আমি করব" => Yield,
        "tap here" | "इसे टैप करो" | "इसे दबाओ" | "यहाँ टैप करो" | "এটা চাপো" | "এখানে চাপ দাও" => {
            Activate
        }
        "show me how to teach hey goldy"
        | "how do i teach hey goldy"
        | "show me how to teach “hey goldy”" => Point {
            label: Label::TeachWake,
        },
        "where do i make the letters bigger" | "how can i make text larger" => FontHelp,
        "show grid" | "show the grid" | "show a grid" => Grid,
        "cursor thoda right le jao" | "cursor thoda right" => Move {
            direction: Direction::Right,
        },
        "cursor thoda left le jao" => Move {
            direction: Direction::Left,
        },
        _ => return named_or_contextual(q, active),
    };
    Some(standalone)
}

fn named_or_contextual(q: &str, active: bool) -> Option<Command> {
    use Command::*;
    if q.starts_with("show me where to search for ") {
        return Some(
            if safety::sensitive(q) || q.contains(" and ") || q.contains(" then ") {
                Blocked
            } else {
                Point {
                    label: Label::Search,
                }
            },
        );
    }
    if active && let Some(cmd) = contextual(q) {
        return Some(cmd);
    }
    if let Some(parts) = POINT.captures(q) {
        let label = Label::named(&parts[1]);
        if q.starts_with("where is ") && label.is_none() {
            return None;
        }
        if safety::sensitive(q) {
            return Some(Blocked);
        }
        return Some(label.map_or(Unsupported, |label| Point { label }));
    }
    if let Some(parts) = TAP.captures(q) {
        if safety::sensitive(q) {
            return Some(Blocked);
        }
        let target = &parts[1];
        if matches!(
            target,
            "that"
                | "this"
                | "it"
                | "there"
                | "that one"
                | "this one"
                | "selected"
                | "selected item"
                | "selection"
        ) {
            return Some(Activate);
        }
        if let Some(label) = Label::named(target) {
            return Some(Direct { label });
        }
        if active
            || matches!(
                target.split_whitespace().next(),
                Some("this" | "that" | "it" | "there" | "selected")
            )
        {
            return Some(Unsupported);
        }
    }
    if [
        "cursor",
        "point to",
        "point at",
        "tap that",
        "click that",
        "i'll take over",
        "पॉइंट टू",
        "दिखाओ",
        "দেখাও",
    ]
    .iter()
    .any(|prefix| q == *prefix || q.strip_prefix(prefix).is_some_and(|s| s.starts_with(' ')))
    {
        return Some(if safety::sensitive(q) {
            Blocked
        } else {
            Unsupported
        });
    }
    None
}

fn contextual(q: &str) -> Option<Command> {
    use Command::*;
    Some(match q {
        "undo" | "undo my last edit" => Undo,
        "redo" | "redo my last edit" => Redo,
        "wait" | "cancel" | "clear everything" | "cancel task" | "pause cursor" | "pause" => Yield,
        "what does this do"
        | "what does that do"
        | "explain this control"
        | "repeat more slowly"
        | "explain in my language"
        | "what changed"
        | "that one" => Explain,
        "show me what i can say here" | "what can i say here" | "read the options" => Options,
        "थोड़ा बाएं" | "थोड़ा बाएँ" | "thoda left" | "একটু বামে" | "இடப்பக்கம் கொஞ்சம் நகர்த்து" => {
            Move {
                direction: Direction::Left,
            }
        }
        "थोड़ा दाएं" | "थोड़ा दाएँ" | "thoda right" | "একটু ডানে" => {
            Move {
                direction: Direction::Right,
            }
        }
        "थोड़ा ऊपर"
        | "একটু উপরে"
        | "ऊपर वाले पर जाओ"
        | "no, the one above"
        | "no the one above"
        | "the one above"
        | "above" => Move {
            direction: Direction::Up,
        },
        "थोड़ा नीचे"
        | "একটু নিচে"
        | "no, the one below"
        | "no the one below"
        | "the one below"
        | "below" => Move {
            direction: Direction::Down,
        },
        "the next button" | "next button" | "next control" | "the other one" | "wrong one"
        | "again" => Cycle { delta: 1 },
        "the previous button" | "previous control" => Cycle { delta: -1 },
        "the last visible item" => Pick {
            ordinal: -1,
            role: None,
        },
        "doosra wala dikhao" | "दूसरा वाला दिखाओ" | "দ্বিতীয়টা দেখাও" | "రెండోది చూపించు" => {
            Pick {
                ordinal: 2,
                role: None,
            }
        }
        "center" | "center cursor" | "centre" | "center the cursor" | "start over" => {
            Position { x: 1, y: 1 }
        }
        "top left" | "top left corner" => Position { x: 0, y: 0 },
        "top right" | "top right corner" => Position { x: 2, y: 0 },
        "bottom left" | "bottom left corner" => Position { x: 0, y: 2 },
        "park" | "park cursor" | "bottom right" | "bottom right corner" => Position { x: 2, y: 2 },
        "go halfway up" | "halfway up" => Motion {
            x: 0,
            y: -1,
            dp: -1,
            continuous: false,
        },
        "freeze" | "freeze cursor" | "stop moving" => Freeze,
        "slow down" | "move slowly" => Slower,
        "circle it" => Annotate { mark: Mark::Circle },
        "box it" | "draw a box" => Annotate { mark: Mark::Box },
        "show an arrow" | "point there" => Annotate { mark: Mark::Arrow },
        "show where to swipe" => Annotate { mark: Mark::Swipe },
        "pin this hint" => Annotate { mark: Mark::Note },
        "use a white background" => Annotate { mark: Mark::White },
        "clear that note" | "clear the note" | "clear marks" => Annotate { mark: Mark::None },
        "scroll down" | "scroll down a little" | "page down" | "swipe up" => {
            Scroll { forward: true }
        }
        "scroll up" | "scroll up a little" | "page up" | "swipe down" => Scroll { forward: false },
        "run search" | "search now" | "search" | "run the search" => SearchNow,
        "open that result" => OpenResult,
        "enter" | "yes" | "continue" | "double tap" | "double tap it" | "long press"
        | "long press it" | "refresh" | "zoom in" | "zoom out" | "paste" | "copy" | "send"
        | "submit" => Unsupported,
        _ => return motion_or_number(q),
    })
}

fn motion_or_number(q: &str) -> Option<Command> {
    use Command::*;
    let normalized = q.chars().map(digit).collect::<String>();
    if let Some(m) = PICK.captures(&normalized) {
        let ordinal = match &m[1] {
            "first" => 1,
            "second" => 2,
            "third" => 3,
            "fourth" => 4,
            "fifth" => 5,
            "sixth" => 6,
            "seventh" => 7,
            "eighth" => 8,
            "ninth" => 9,
            "last" => -1,
            s => s.parse().ok()?,
        };
        let role = m
            .get(2)
            .is_some_and(|s| s.as_str().ends_with("result"))
            .then_some(Label::Result);
        return Some(Pick { ordinal, role });
    }
    if let Some(m) = MOVE.captures(q) {
        return Some(Move {
            direction: match &m[1] {
                "left" => Direction::Left,
                "right" => Direction::Right,
                "up" => Direction::Up,
                _ => Direction::Down,
            },
        });
    }
    let m = MOTION.captures(&normalized)?;
    if m.get(3).is_some() && m.get(5).is_some() {
        return Some(Unsupported);
    }
    let prefix = m.get(1).map(|s| s.as_str());
    let dp = if let Some(amount) = m.get(3).or_else(|| m.get(5)) {
        amount.as_str().parse().ok()?
    } else if prefix == Some("fine tune") {
        4
    } else if m.get(2).is_some_and(|s| s.as_str() == "lot") {
        144
    } else {
        42
    };
    if !(1..=320).contains(&dp) {
        return Some(Unsupported);
    }
    let (x, y) = match &m[4] {
        "left" => (-1, 0),
        "right" => (1, 0),
        "up" => (0, -1),
        "down" => (0, 1),
        "up left" => (-1, -1),
        "up right" => (1, -1),
        "down left" => (-1, 1),
        "down right" => (1, 1),
        _ => return None,
    };
    Some(Motion {
        x,
        y,
        dp,
        continuous: prefix == Some("keep moving"),
    })
}
