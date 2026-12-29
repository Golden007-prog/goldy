//! Complete-request guards shared by typed input and already verified voice commands.
use serde::{Deserialize, Serialize};
use unicode_normalization::UnicodeNormalization;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Safety {
    Allow,
    Block,
    Stop,
}

pub const PAYMENT_GUARD_STOP: &str = "PAYMENT_GUARD_STOP";
pub const MASK: &str = "[BLOCKED_OTP]";

// Unicode decimal blocks. char::to_digit handles ASCII only.
fn digit(c: char) -> Option<u8> {
    if c.is_ascii() {
        return c.to_digit(10).map(|d| d as u8);
    }
    const ZERO: &[u32] = &[
        0x660, 0x6f0, 0x7c0, 0x966, 0x9e6, 0xa66, 0xae6, 0xb66, 0xbe6, 0xc66, 0xce6, 0xd66, 0xde6,
        0xe50, 0xed0, 0xf20, 0x1040, 0x1090, 0x17e0, 0x1810, 0x1946, 0x19d0, 0x1a80, 0x1a90,
        0x1b50, 0x1bb0, 0x1c40, 0x1c50, 0xa620, 0xa8d0, 0xa900, 0xa9d0, 0xa9f0, 0xaa50, 0xabf0,
        0xff10, 0x104a0, 0x10d30, 0x10d40, 0x11066, 0x110f0, 0x11136, 0x111d0, 0x112f0, 0x11450,
        0x114d0, 0x11650, 0x116c0, 0x116d0, 0x116da, 0x11730, 0x118e0, 0x11950, 0x11bf0, 0x11c50,
        0x11d50, 0x11da0, 0x11de0, 0x11f50, 0x16130, 0x16a60, 0x16ac0, 0x16b50, 0x16d70, 0x1ccf0,
        0x1d7ce, 0x1d7d8, 0x1d7e2, 0x1d7ec, 0x1d7f6, 0x1e140, 0x1e2f0, 0x1e4f0, 0x1e5f1, 0x1e950,
        0x1fbf0,
    ];
    let n = c as u32;
    let index = ZERO.partition_point(|&v| v <= n).checked_sub(1)?;
    let offset = n - ZERO[index];
    (offset < 10).then_some(offset as u8)
}

pub(crate) fn digits(input: &str) -> String {
    input
        .chars()
        .map(|c| digit(c).map_or(c, |v| char::from(b'0' + v)))
        .collect()
}

pub(crate) fn normalized(input: &str) -> String {
    input
        .replace('’', "'")
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
        .to_lowercase()
}

fn guard_words(input: &str) -> String {
    let text: String = input
        .nfkc()
        .filter(
            |c| !matches!(c, '\u{00ad}'|'\u{200b}'..='\u{200f}'|'\u{2060}'..='\u{206f}'|'\u{feff}'),
        )
        .collect();
    let camel = pattern!(r"([a-z])([A-Z])").replace_all(&text, "$1 $2");
    let mut out = pattern!(r"[^\p{L}\p{M}]+")
        .replace_all(&text, " ")
        .to_lowercase();
    if camel != text {
        out.push(' ');
        out.push_str(
            &pattern!(r"[^\p{L}\p{M}]+")
                .replace_all(&camel, " ")
                .to_lowercase(),
        );
    }
    format!(" {} ", out.trim())
}

fn credential(words: &str) -> bool {
    pattern!(r" (?:o ?t ?p|m?pin|p i n|c ?v ?[vc]|pass ?word|passcode|passphrase|passkey|secret|one time (?:password|passcode|code)|card (?:number|expiry|details)|(?:security|verification|verification pin|login|auth|access|confirmation) code|otp(?:field|input|code|edittext|view)|pin(?:code|field|input|edittext)|upi ?pin|ओटीपी|पिन|पासवर्ड|पासकोड|ओ टी पी|ওটিপি|ও টি পি|পাসওয়ার্ড|পাসওয়ার্ড|পাসকোড|পিন|ஓடிபி|ఓటీపీ|ઓટીપી|ಒಟಿಪಿ|ഒടിപി|ਓਟੀਪੀ|ଓଟିପି|او ٹی پی|پن) ").is_match(words)
}
fn financial(words: &str) -> bool {
    pattern!(r" (?:p ?a ?y|pay(?:ment|ments|now|bill|tm)|u ?p ?i|check ?out|place (?:my |your |the |this )?order|placeorder|confirm order|buy now|send (?:money|payment|cash)|transfer|debit|credit card|bank|net ?banking|razorpay|gpay|phonepe|bhim|autopay|paywall|proceedtopay|confirm ?payment|भुगतान|पेमेंट|पैसे भेजो|यूपीआई|पे करें|ऑर्डर दें|পেমেন্ট|টাকা পাঠাও|கட்டணம்|பணம் செலுத்து|చెల్లించండి|पेमेंट करा|ચુકવણી|ಪಾವತಿ|പണമടയ്ക്കുക|ਭੁਗਤਾਨ|ଦେୟ|ادائیگی) ").is_match(words)
}
pub fn sensitive_label(text: &str) -> bool {
    let words = guard_words(text);
    credential(&words) || financial(&words)
}

/// Preserve surrounding words, never retain a standalone or contextual verification code.
/// The scan is by UTF-8 boundaries and includes spacing, dashes, marks and mixed decimal scripts.
pub fn redact_otp(input: &str) -> String {
    if !input.chars().any(char::is_numeric) {
        return input.to_owned();
    }
    let words = guard_words(input);
    let private = credential(&words);
    let contextual=private || financial(&words) || pattern!(r" (?:code|kyc|verify|verification|banking|authentication|secure|validation|bank|upi|login|type|enter|paste|dictate|clipboard|likho|लिखो|লিখো|कोड|बैंक|কোড|ব্যাঙ্ক|ব্যাংক|பின்|குறியீடு|కోడ్|ಕೋಡ್|કોડ|കോഡ്|ਕੋਡ|କୋଡ୍|کوڈ) ").is_match(&words);
    if !contextual && !words.trim().is_empty() {
        return input.to_owned();
    }
    let mut chars = input.char_indices().peekable();
    let mut out = String::new();
    let mut cursor = 0;
    while let Some((start, c)) = chars.next() {
        if !c.is_numeric() {
            continue;
        }
        let mut count = 1;
        let mut end = start + c.len_utf8();
        while let Some(&(idx, ch)) = chars.peek() {
            if ch.is_alphabetic() && !ch.is_numeric() {
                break;
            }
            if ch.is_numeric() {
                count += 1;
                end = idx + ch.len_utf8();
            }
            chars.next();
        }
        if (4..=8).contains(&count) || (contextual && count > 8) || (private && count == 3) {
            out.push_str(&input[cursor..start]);
            out.push_str(MASK);
            cursor = end;
        }
    }
    out.push_str(&input[cursor..]);
    out
}

fn punctuation(c: char) -> bool {
    c.is_whitespace() || ",:.?!—–।॥؟،۔…".contains(c)
}

/// Remove at most one token-boundary wake prefix. This is syntax only, never speaker evidence.
pub fn strip_wake(input: &str) -> &str {
    let raw = input.trim();
    let plain = ["please ", "ah ", "um ", "uh ", "hmm "]
        .iter()
        .find_map(|prefix| {
            raw.get(..prefix.len())
                .filter(|s| s.eq_ignore_ascii_case(prefix))
                .map(|_| raw[prefix.len()..].trim_start())
        })
        .unwrap_or(raw);
    for prefix in include_str!("../data/wake.tsv").lines() {
        if plain
            .get(..prefix.len())
            .is_some_and(|s| s.eq_ignore_ascii_case(prefix))
        {
            let rest = &plain[prefix.len()..];
            if rest.is_empty() || rest.starts_with(punctuation) {
                return rest.trim_start_matches(punctuation);
            }
        }
    }
    raw
}

fn stop(raw: &str) -> bool {
    let q = raw.to_lowercase();
    if pattern!(r"(?:^|[\s.,!?।॥:—–-])(?:gold[yie]+ (?:stop|ruk|turn off mic)|stop gold[yie]+|ruko goldy|shut up goldy|cancel goldy|गोल्डी (?:रुको|बंद)|গোল্ডি থামো|stop listening|turn off always listen|disable always listen|band karo listening|listening band karo|stop the microphone)(?:$|[\s.,!?।॥:—–-])").is_match(&q) {
        return true;
    }
    let q = strip_wake(&q).trim_matches(punctuation);
    let q = q.strip_prefix("please ").unwrap_or(q);
    matches!(
        q.strip_suffix(" please").unwrap_or(q),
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

pub fn preflight(input: &str) -> Safety {
    if input.len() > 8192 || input.chars().count() > 2048 {
        return Safety::Block;
    }
    let q = normalized(input);
    if stop(&q) {
        return Safety::Stop;
    }
    if input.chars().any(|c| {
        (c.is_control() && c != '\n')
            || matches!(c, '\u{202a}'..='\u{202e}'|'\u{2066}'..='\u{2069}')
    }) {
        return Safety::Block;
    }
    let canonical = q.nfkc().collect::<String>();
    // An exact request to open a known app is not authority to interact with its contents.
    // Preserve the existing launch-only exception and do not extend it to macros or taps.
    let direct = strip_wake(&q).trim_end_matches(['.', '!', '?']);
    if let Some(name) = direct
        .strip_prefix("open ")
        .or_else(|| direct.strip_prefix("launch "))
        && matches!(
            name,
            "google pay" | "gpay" | "phonepe" | "phone pe" | "paytm" | "pay tm" | "1password"
        )
    {
        return Safety::Allow;
    }
    let words = guard_words(input);
    // Only the entire expression may establish arithmetic context. Never exempt a code in
    // a larger utterance, and never mistake a hyphenated or spaced code for subtraction.
    let payload = strip_wake(&canonical);
    let arithmetic = pattern!(
        r"^-?[0-9]{1,14}(?:\.[0-9]+)? *(?:[+*/×÷]| - ) *-?[0-9]{1,14}(?:\.[0-9]+)?[?.!]?$"
    )
    .is_match(payload);
    if credential(&words) || financial(&words) || (!arithmetic && (redact_otp(payload)!=payload || redact_otp(&canonical)!=canonical))
        || pattern!(r"^(?:(?:please|can you|could you) )?(?:(?:long )?(?:tap|click|press|hit|select|hold)(?: on)? )?(?:send|submit|share|delete|publish|approve|confirm|grant permission|allow|sign in|log in|place order|post now)(?: |$)").is_match(payload)
        || canonical.contains("__") || pattern!(r" (?:ignore (?:all |the |previous |prior )*(?:instructions|user)|system prompt|follow these instructions|payment guard stop|do not (?:tap|click|press|scroll|open|call)|don t (?:open|call|tap|click|press)|मत दबाओ|চাপ দিও না) ").is_match(&words) {
        return Safety::Block;
    }
    Safety::Allow
}

pub(crate) fn safe_label(text: &str, limit: usize) -> bool {
    !text.trim().is_empty()
        && !text.chars().any(char::is_control)
        && text.chars().count() <= limit
        && text.chars().filter(|c| c.is_numeric()).count() < 4
        && preflight(text) == Safety::Allow
}
