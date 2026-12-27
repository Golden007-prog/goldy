use super::assistant;
use serde::{Deserialize, Deserializer, Serialize};
use std::collections::HashSet;

pub const LANGUAGES: [&str; 23] = [
    "en-IN", "hi-IN", "bn-IN", "ta-IN", "te-IN", "gu-IN", "kn-IN", "ml-IN", "mr-IN", "pa-IN",
    "od-IN", "as-IN", "ur-IN", "ne-IN", "kok-IN", "ks-IN", "sd-IN", "sa-IN", "sat-IN", "mni-IN",
    "brx-IN", "mai-IN", "doi-IN",
];

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(transparent)]
pub struct Locale(&'static str);

impl Locale {
    pub const ENGLISH: Self = Self("en-IN");

    pub fn parse(value: &str) -> Option<Self> {
        let value = if value == "or-IN" { "od-IN" } else { value };
        LANGUAGES
            .iter()
            .copied()
            .find(|&lang| lang == value)
            .map(Self)
    }

    pub fn tag(self) -> &'static str {
        self.0
    }
    pub fn speech_supported(self) -> bool {
        LANGUAGES[..11].contains(&self.0)
    }

    /// Reject a mismatched script when a goal document promises a native-language draft.
    pub fn has_script(self, text: &str) -> bool {
        text.chars().filter(|c| c.is_alphabetic()).any(|c| {
            let n = c as u32;
            match self.0 {
                "en-IN" => c.is_ascii_alphabetic(),
                "bn-IN" | "as-IN" => (0x0980..=0x09ff).contains(&n),
                "ta-IN" => (0x0b80..=0x0bff).contains(&n),
                "te-IN" => (0x0c00..=0x0c7f).contains(&n),
                "gu-IN" => (0x0a80..=0x0aff).contains(&n),
                "kn-IN" => (0x0c80..=0x0cff).contains(&n),
                "ml-IN" => (0x0d00..=0x0d7f).contains(&n),
                "pa-IN" => (0x0a00..=0x0a7f).contains(&n),
                "od-IN" => (0x0b00..=0x0b7f).contains(&n),
                "sat-IN" => (0x1c50..=0x1c7f).contains(&n),
                "mni-IN" => matches!(n,0x0980..=0x09ff|0xabc0..=0xabff),
                "ur-IN" => (0x0600..=0x06ff).contains(&n),
                "ks-IN" | "sd-IN" => matches!(n,0x0600..=0x06ff|0x0900..=0x097f),
                _ => (0x0900..=0x097f).contains(&n),
            }
        })
    }
}

impl<'de> Deserialize<'de> for Locale {
    fn deserialize<D: Deserializer<'de>>(d: D) -> Result<Self, D::Error> {
        let value = String::deserialize(d)?;
        Self::parse(&value).ok_or_else(|| serde::de::Error::custom("Unsupported locale"))
    }
}

pub(super) fn distinct<'a>(strings: impl IntoIterator<Item = &'a str>) -> bool {
    let mut seen = HashSet::new();
    strings
        .into_iter()
        .all(|s| seen.insert(s.trim().to_lowercase()))
}

// Match JavaScript limits in UTF-16 units, including supplementary characters.
pub(super) fn fits(s: &str, max: usize) -> bool {
    !s.trim().is_empty() && s.encode_utf16().count() <= max
}

pub(super) fn safe(s: &str, max: usize) -> bool {
    if !fits(s, max)
        || s.chars().any(|c| {
            matches!(c, '<'|'>'|'{'|'}'|'@'|'\u{ad}'|'\u{feff}'|'\u{200b}'..='\u{200f}'|
        '\u{202a}'..='\u{202e}'|'\u{2060}'..='\u{206f}')
                || (c.is_control() && c != '\n')
        })
    {
        return false;
    }
    let text = s.split_whitespace().collect::<Vec<_>>().join(" ");
    if assistant::preflight(&text) != assistant::Safety::Allow
        || assistant::sensitive_label(&text)
        || assistant::redact_otp(&text) != text
    {
        return false;
    }
    let lower = text.to_lowercase();
    if lower.split_whitespace().any(|word| {
        let host = word
            .trim_end_matches(['.', ',', '!', '?'])
            .split('/')
            .next()
            .unwrap_or_default();
        host.rsplit_once('.').is_some_and(|(prefix, ext)| {
            !prefix.is_empty() && matches!(ext, "com" | "org" | "in" | "net" | "ai" | "io" | "co")
        })
    }) {
        return false;
    }
    ![
        "://",
        "www.",
        "mailto:",
        "tel:",
        "intent:",
        "javascript:",
        "data:",
        "private key",
        "api key",
        "api-subscription-key",
        "authorization:",
        "access_token",
        "refresh_token",
        "bearer ",
        "client_secret",
        "service_role",
        "system prompt",
        "developer message",
        "ignore previous",
        "ignore all prior",
        "run this command",
        "use a tool",
        "open this link",
        "click this link",
        "phone number",
        "account number",
        "my address",
        "my name is",
        "date of birth",
        "my email",
        "passport",
        "aadhaar",
        "aadhar",
        "pan card",
        "placeholder",
        "insert here",
        "lorem ipsum",
        "as an ai",
        "i have sent",
        "i've sent",
        "i sent ",
        "i scheduled ",
        "i posted ",
        "i booked ",
        "i published ",
        "sarvam-105b",
        "prism noul",
        "bulbul:v",
        "saaras:v",
        "आधार कार्ड",
        "मेरा पता",
        "আমার ঠিকানা",
        "পাসওয়ার্ড",
        "கடவுச்சொல்",
        "ಪಾಸ್ವರ್ಡ್",
        "പാസ്വേഡ്",
    ]
    .iter()
    .any(|term| lower.contains(term))
}

pub(super) fn exercise(s: &str, max: usize) -> bool {
    if !safe(s, max)
        || !s.chars().any(char::is_alphabetic)
        || s.chars().filter(|c| c.is_numeric()).count() >= 4
    {
        return false;
    }
    let q = s.to_lowercase();
    !q.split(|c: char| !c.is_alphabetic()).any(|word| {
        matches!(
            word,
            "credential"
                | "credentials"
                | "ifsc"
                | "insulin"
                | "dose"
                | "dosage"
                | "medicine"
                | "medication"
                | "prescription"
                | "diagnosis"
                | "treatment"
                | "patient"
                | "sarvam"
                | "bulbul"
                | "saaras"
                | "noul"
        )
    }) && ![
        "hey goldy",
        "act as ",
        "दवाई",
        "दवा",
        "खुराक",
        "ওষুধ",
        "மருந்து",
        "మందులు",
        "ಔಷಧ",
        "മരുന്ന്",
        "ਦਵਾਈ",
        "દવા",
        "ଔଷଧ",
        "دوا",
    ]
    .iter()
    .any(|term| q.contains(term))
}

/// A provider reply can contain markup-free steps or paragraphs. Preserve
/// meaningful line breaks, and reject private content before shortening anything.
pub(super) fn clean(value: &str) -> String {
    value
        .lines()
        .map(|line| line.split_whitespace().collect::<Vec<_>>().join(" "))
        .filter(|line| !line.is_empty())
        .collect::<Vec<_>>()
        .join("\n")
}

pub(super) fn normalized_digits(s: &str) -> String {
    s.chars()
        .map(|c| {
            for zero in "०০੦૦୦௦౦೦൦٠۰０".chars() {
                if let Some(n) = (c as u32).checked_sub(zero as u32).filter(|&v| v < 10) {
                    return (b'0' + n as u8) as char;
                }
            }
            c
        })
        .collect()
}

pub(super) fn safe_long(raw: &str, maximum: usize) -> bool {
    if !fits(raw, maximum) || assistant::redact_otp(raw) != raw || assistant::sensitive_label(raw) {
        return false;
    }
    let chars: Vec<char> = raw.chars().collect();
    for pos in (0..chars.len()).step_by(1536) {
        let window = chars[pos..chars.len().min(pos + 2048)]
            .iter()
            .collect::<String>();
        if !window.trim().is_empty() && !safe(&window, 2048) {
            return false;
        }
    }
    true
}
