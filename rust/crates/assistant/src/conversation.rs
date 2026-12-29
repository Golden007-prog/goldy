//! A single expiring, owner-bound conversation turn. No files, command dispatch or transport.
//! The caller supplies a monotonic timestamp and must clear on cancellation or logout.
use crate::{Safety, language, preflight, redact_otp, sensitive_label};
use serde::Serialize;

const MAX_AGE_MS: u64 = 120_000;

#[derive(Clone, Serialize, PartialEq, Eq)]
pub struct Pair {
    pub question: String,
    pub answer: String,
}

struct Turn {
    owner: String,
    pair: Pair,
    observed: u64,
    language: Option<String>,
}

#[derive(Default)]
pub struct Memory {
    last: Option<Turn>,
    generation: u64,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AnswerRequest {
    pub locale: String,
    pub auto_language: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub previous_turn: Option<Pair>,
    #[serde(skip)]
    bound: Option<(u64, String, String, u64)>,
}

fn permitted(value: &str, limit: usize) -> bool {
    !value.trim().is_empty() && value.encode_utf16().count()<=limit
        && !pattern!(r"(?i)(?:@|://|\p{Cf}|\p{Nd}(?:[ .-]*\p{Nd}){3}|__|\b(?:phone number|address|account|my name|medical|private|screen|clipboard|password|contact|camera|bank|credit card|access token)\b|स्क्रीन|क्लिपबोर्ड|पासकोड|स्क्रिन|স্ক্রিন|স্ক্রীন|ক্লিপবোর্ড|পাসওয়ার্ড|পাসকোড)").is_match(value)
        && !sensitive_label(value) && redact_otp(value)==value && preflight(value)==Safety::Allow
}

fn prior_language(answer: &str, request: &AnswerRequest) -> Option<String> {
    if !request.auto_language {
        return Some(request.locale.clone());
    }
    let mut counts = [0; 11];
    let mut letters = 0;
    for c in answer.chars().filter(|c| c.is_alphabetic()) {
        letters += 1;
        let group = match c as u32 {
            0x900..=0x97f => 0,
            0x980..=0x9ff => 1,
            0xb80..=0xbff => 2,
            0xc00..=0xc7f => 3,
            0xc80..=0xcff => 4,
            0xd00..=0xd7f => 5,
            0xa80..=0xaff => 6,
            0xa00..=0xa7f => 7,
            0xb00..=0xb7f => 8,
            0x600..=0x6ff => 9,
            _ if c.is_ascii_alphabetic() => 10,
            _ => continue,
        };
        counts[group] += 1;
    }
    if letters < 2 {
        return None;
    }
    let script = counts.iter().position(|v| 2 * v > letters)?;
    let name = match script {
        0 if request.locale.starts_with("mr-") => "mr-IN",
        0 => "hi-IN",
        1 if request.locale.starts_with("as-") => "as-IN",
        1 => "bn-IN",
        2 => "ta-IN",
        3 => "te-IN",
        4 => "kn-IN",
        5 => "ml-IN",
        6 => "gu-IN",
        7 => "pa-IN",
        8 => "od-IN",
        9 => "ur-IN",
        _ if pattern!(r"(?i)\b(?:is|are|am|the|a|they|this|these|it|to|from|with|and)\b")
            .is_match(answer) =>
        {
            if request.locale.starts_with("en-") {
                &request.locale
            } else {
                "en-IN"
            }
        }
        _ => return None,
    };
    Some(name.into())
}

impl Memory {
    pub fn clear(&mut self) {
        self.last = None;
        self.generation = self.generation.wrapping_add(1);
    }

    pub fn request(
        &mut self,
        owner: &str,
        question: &str,
        preferred: &str,
        automatic: bool,
        screen: bool,
        now_ms: u64,
    ) -> AnswerRequest {
        self.generation = self.generation.wrapping_add(1);
        let preference = if language::valid_locale(preferred) {
            preferred
        } else {
            "en-IN"
        };
        let eligible =
            !screen && !owner.trim().is_empty() && owner.len() <= 256 && permitted(question, 360);
        let q = language::unquoted(question);
        let q = q.trim_end_matches(['?', '!', '.', '।']);
        let target = language::explicit(q);
        let brief=pattern!(r"^(?:why|how so|again|repeat|shorter|simpler|simplify|continue|go on|tell me more|more|(?:say|explain|repeat|simplify) (?:it|that)(?: again)?|make (?:it|that) (?:shorter|simpler|clearer)|(?:give (?:me )?)?(?:an |another |one |one more )?example)$").is_match(q);
        let language_change = target.is_some()
            && !pattern!(r"^(?:what|how|where|why|when|which|who)\b").is_match(q)
            && (q.split_whitespace().count() <= 3
                || pattern!(r"(?i)\b(?:it|that|reply|respond|answer|इसे|এটা|উত্তর)\b").is_match(q));
        let follows=brief || language_change || pattern!(r"^(?:give me (?:another )?example|what about |and what |tell me more|make (?:it|that)|explain (?:it|that|more)|say (?:it|that)|aur batao|phir se|samjhao|(?:ek )?aur example|और बताओ|समझाओ|इसे|इसका|क्यों|उदाहरण|एक और|আরও|আরো|আরেকটা|আরেকটি|একটা example|কেন|এটা|এর মানে|সহজ করে|উদাহরণ)").is_match(q);
        let previous = self.last.take().filter(|turn| {
            eligible
                && follows
                && turn.owner == owner
                && now_ms
                    .checked_sub(turn.observed)
                    .is_some_and(|age| age <= MAX_AGE_MS)
        });
        let locale = if let Some(code) = target {
            Some(
                if code.starts_with("en-") && preference.starts_with("en-") {
                    preference.to_owned()
                } else {
                    code.to_owned()
                },
            )
        } else if !automatic {
            Some(preference.to_owned())
        } else if brief {
            previous.as_ref().and_then(|turn| turn.language.clone())
        } else {
            None
        };
        AnswerRequest {
            auto_language: locale.is_none(),
            locale: locale.unwrap_or_else(|| preference.into()),
            previous_turn: previous.map(|turn| turn.pair),
            bound: eligible.then(|| (self.generation, owner.into(), question.into(), now_ms)),
        }
    }

    /// Remember only an approved answer. Never call with screen, document or rehearsal content.
    pub fn remember(
        &mut self,
        owner: &str,
        question: &str,
        answer: &str,
        request: &AnswerRequest,
        approved: bool,
        now_ms: u64,
    ) {
        let Some((generation, account, original, started)) = &request.bound else {
            return;
        };
        if *generation != self.generation {
            return;
        }
        self.clear();
        if !approved
            || account != owner
            || original != question
            || now_ms
                .checked_sub(*started)
                .is_none_or(|age| age > MAX_AGE_MS)
            || !permitted(answer, 800)
        {
            return;
        }
        self.last = Some(Turn {
            owner: owner.into(),
            pair: Pair {
                question: question.into(),
                answer: answer.into(),
            },
            observed: now_ms,
            language: prior_language(answer, request),
        });
    }
}
