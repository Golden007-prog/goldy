//! A requested answer language applies only to this turn. Quoted text cannot change routing.
use crate::catalog;
use std::{collections::HashSet, sync::LazyLock};

pub(crate) fn valid_locale(tag: &str) -> bool {
    static CODES: LazyLock<HashSet<&str>> = LazyLock::new(|| {
        catalog::languages()
            .iter()
            .map(|l| l.id)
            .chain(["or-IN"])
            .collect()
    });
    CODES.contains(tag)
}

pub(crate) fn locale_name(raw: &str) -> Option<&'static str> {
    Some(match raw {
        "english" | "इंग्लिश" | "अंग्रेजी" | "अंग्रेज़ी" | "ইংরেজি" | "ইংরেজী" | "ইংলিশ" => {
            "en-IN"
        }
        "hindi" | "हिंदी" | "हिन्दी" | "হিন্দি" | "হিন্দী" => {
            "hi-IN"
        }
        "bengali" | "bangla" | "बंगला" | "बांग्ला" | "बंगाली" | "বাংলা" => {
            "bn-IN"
        }
        "tamil" | "தமிழ்" => "ta-IN",
        "telugu" | "తెలుగు" => "te-IN",
        "marathi" | "मराठी" => "mr-IN",
        "gujarati" | "ગુજરાતી" => "gu-IN",
        "kannada" | "ಕನ್ನಡ" => "kn-IN",
        "malayalam" | "മലയാളം" => "ml-IN",
        "punjabi" | "ਪੰਜਾਬੀ" => "pa-IN",
        "odia" | "oriya" | "ଓଡ଼ିଆ" => "od-IN",
        "assamese" | "অসমীয়া" => "as-IN",
        "urdu" | "उर्दू" | "উর্দু" | "اردو" => "ur-IN",
        _ => return None,
    })
}

pub(crate) fn explicit(q: &str) -> Option<&'static str> {
    let normal = q.replace("ज़", "ज").replace('ज़', "ज").replace("য়", "য়");
    let normal = pattern!(r"[^\p{L}\p{M}\p{N}]+").replace_all(&normal, " ");
    let q = normal.trim();
    if pattern!(r"(?:^|\s)(?:not|don ?t|never|नहीं|मत|না|nahi|nahin)(?:\s|$)").is_match(q)
    {
        return None;
    }
    let words: Vec<_> = q
        .split_whitespace()
        .filter(|s| !matches!(*s, "please" | "kindly" | "कृपया"))
        .collect();
    let directive=pattern!(r"(?:^|\s)(?:answer|reply|repeat|respond|explain|translate|say|tell me|summari[sz]e|what is|what are|what does|time|date|shorter|simpler|again|example|बताओ|बताइए|समझाओ|बोलो|जवाब|उत्तर|batao|bataiye|samjhao|bolo|বলুন|বলো|বল|বুঝিয়ে|বোঝাও|লিখুন|লেখো|উত্তর|উত্তরটা|অনুবাদ)(?:\s|$)").is_match(q);
    let mut found = None;
    for (index, &word) in words.iter().enumerate() {
        let word = word.trim_matches([',', '.', '!', '?', '।']);
        let base = word
            .strip_suffix("তে")
            .or_else(|| word.strip_suffix('য়'))
            .or_else(|| word.strip_suffix("য়"))
            .unwrap_or(word);
        let Some(code) = locale_name(base) else {
            continue;
        };
        let before = &words[..index];
        let after = &words[index + 1..];
        let linked = matches!(
            before,
            [.., "in" | "into"] | [.., "in" | "into", "plain" | "simple" | "easy"]
        ) || matches!(after, ["में" | "मे" | "mein" | "me" | "ভাষায়" | "e" | "te", ..])
            || base != word;
        let only = words.len() <= 2
            && (words.contains(&"only") || linked || (words.len() == 1 && q.contains("please")));
        if linked && directive || only {
            if found.is_some() {
                return None;
            }
            found = Some(code);
        }
    }
    found
}

pub(crate) fn unquoted(text: &str) -> String {
    let input: String = text.chars().take(1000).collect();
    let unquoted = pattern!(r#"“[^”]*”|‘[^’]*’|"[^"]*"|'[^']*'|\x60[^\x60]*\x60"#)
        .replace_all(&input, " quoted ");
    crate::safety::normalized(&unquoted)
}

/// BCP-47 speech locale, preserving the original dialect for settings and avoiding unsupported claims.
pub fn reply_language(text: &str, preferred: &str) -> String {
    let preferred = if valid_locale(preferred) {
        preferred
    } else {
        "en-IN"
    };
    let q = unquoted(text);
    if let Some(locale) = explicit(&q) {
        if locale == "en-IN" && preferred.starts_with("en-") {
            return preferred.to_owned();
        }
        return locale.to_owned();
    }
    let mut counts = [0_u16; 11];
    for ch in q.chars() {
        let index = match ch as u32 {
            0x0900..=0x097f => 0,
            0x0980..=0x09ff => 1,
            0x0b80..=0x0bff => 2,
            0x0c00..=0x0c7f => 3,
            0x0c80..=0x0cff => 4,
            0x0d00..=0x0d7f => 5,
            0x0a80..=0x0aff => 6,
            0x0a00..=0x0a7f => 7,
            0x0b00..=0x0b7f => 8,
            0x0600..=0x06ff => 9,
            _ if ch.is_ascii_alphabetic() => 10,
            _ => continue,
        };
        if ch.is_alphabetic() {
            counts[index] += 1;
        }
    }
    let (script, &count) = counts
        .iter()
        .take(10)
        .enumerate()
        .max_by_key(|(_, n)| *n)
        .unwrap();
    if count == 0 {
        if pattern!(r"(?:^| )(?:batao|bataiye|kaise|kya|hai|kitna|kitne|kholo|dikhao|samjhao|abhi|paani|pani|baj[ae]|haan|nahin|karo|piya)(?: |$)").is_match(&q) {
            return "hi-IN".into();
        }
        return preferred.to_owned();
    }
    let code = match script {
        0 if preferred.starts_with("mr-")
            || ["वाज", "आता", "आहे", "मला", "पाणी", "मराठी", "माझ"]
                .iter()
                .any(|x| q.contains(x)) =>
        {
            "mr-IN"
        }
        0 => "hi-IN",
        1 if preferred.starts_with("as-") => "as-IN",
        1 => "bn-IN",
        2 => "ta-IN",
        3 => "te-IN",
        4 => "kn-IN",
        5 => "ml-IN",
        6 => "gu-IN",
        7 => "pa-IN",
        8 => "od-IN",
        _ => "ur-IN",
    };
    code.into()
}
