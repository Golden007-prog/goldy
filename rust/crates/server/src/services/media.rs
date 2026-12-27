//! Assistant text, translation, and personal plans. Audio and image capture
//! requests are deliberately outside the text-only relay.
use super::{Deserialize, Locale, Serialize, Value, assistant, catalog, json, parse, text};

fn english() -> Locale {
    Locale::ENGLISH
}
fn yes() -> bool {
    true
}
fn pace() -> f64 {
    1.0
}

#[derive(Deserialize, Serialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct Chat {
    action: String,
    user_query: String,
    #[serde(default = "english")]
    locale: Locale,
    #[serde(default)]
    auto_language: bool,
    #[serde(default = "yes")]
    want_tts: bool,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    speaker_id: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    tts_model: Option<String>,
    #[serde(default = "pace")]
    pace: f64,
}

#[derive(Deserialize, Serialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct Translation {
    action: String,
    locale: Locale,
    text: String,
    #[serde(default)]
    with_audio: bool,
}

#[derive(Deserialize, Serialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct Plan {
    action: String,
    locale: Locale,
    task_title: String,
}

#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields)]
struct PlanStep {
    step: u8,
    title: String,
    duration: String,
    artifact: String,
}

#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields)]
struct Steps {
    ok: bool,
    summary: String,
    steps: [PlanStep; 4],
}

/// Reject incomplete generations, model-initiated tools and ambiguous choices.
pub(super) fn completion_json(reply: &Value, limit: usize) -> Option<Value> {
    let [choice] = reply["choices"].as_array()?.as_slice() else {
        return None;
    };
    let message = &choice["message"];
    if choice.get("finish_reason").is_some_and(|s| s != "stop")
        || message.get("role").is_some_and(|s| s != "assistant")
        || ["tool_calls", "toolCalls", "function_call"]
            .iter()
            .any(|k| {
                message
                    .get(k)
                    .is_some_and(|v| !v.is_null() && v.as_array().is_none_or(|a| !a.is_empty()))
            })
    {
        return None;
    }
    let raw = message["content"].as_str()?;
    if !text::fits(raw, limit) {
        return None;
    }
    serde_json::from_str::<Value>(raw)
        .ok()
        .filter(Value::is_object)
}

fn digit(b: u8) -> Option<u8> {
    Some(match b {
        b'A'..=b'Z' => b - b'A',
        b'a'..=b'z' => b - b'a' + 26,
        b'0'..=b'9' => b - b'0' + 52,
        b'+' => 62,
        b'/' => 63,
        _ => return None,
    })
}

/// Validate the standard Base64 envelope, RIFF size, WAVE marker and format.
/// Invalid optional speech must not turn a valid answer into an error.
pub(super) fn wav(raw: &Value) -> Option<&str> {
    let s = raw.as_str()?;
    if !(101..=4_000_000).contains(&s.len()) || !s.len().is_multiple_of(4) {
        return None;
    }
    let body = s.trim_end_matches('=');
    let pad = s.len() - body.len();
    if pad > 2 || body.bytes().any(|b| digit(b).is_none()) {
        return None;
    }
    let last = digit(*body.as_bytes().last()?)?;
    if (pad == 2 && last & 15 != 0) || (pad == 1 && last & 3 != 0) {
        return None;
    }
    let mut head = [0u8; 45];
    for (bytes, slot) in body.as_bytes()[..60]
        .chunks_exact(4)
        .zip(head.chunks_exact_mut(3))
    {
        let mut n = 0u32;
        for &b in bytes {
            n = n << 6 | u32::from(digit(b)?);
        }
        slot.copy_from_slice(&n.to_be_bytes()[1..]);
    }
    let length = u32::from_le_bytes(head[4..8].try_into().ok()?) as usize;
    let rate = u32::from_le_bytes(head[24..28].try_into().ok()?);
    (&head[..4] == b"RIFF"
        && length.checked_add(8)? == s.len() / 4 * 3 - pad
        && &head[8..16] == b"WAVEfmt "
        && head[20..24] == [1, 0, 1, 0]
        && (8000..=48000).contains(&rate)
        && head[34..36] == [16, 0])
    .then_some(s)
}

fn shortcut(route: &str) -> Option<&'static str> {
    Some(match route {
        "goldy" => "",
        "books" => "Open Books",
        "gym" => "Open Gym",
        "focus" => "Open Focus",
        "skills" => "Open Skills",
        "money" => "Open Savings",
        "family" => "Open Family",
        "post" => "Open Posts",
        _ => return None,
    })
}

fn speech_script(text: &str) -> Option<u32> {
    let mut counts = [0usize; 12];
    for c in text.chars().filter(|c| c.is_alphabetic()) {
        let i = match c as u32 {
            0x0900..=0x0d7f => ((c as usize - 0x0900) / 128) + 1,
            0x0600..=0x06ff => 10,
            _ if c.is_ascii_alphabetic() => 0,
            _ => 11,
        };
        counts[i] += 1;
    }
    let total = counts.iter().sum::<usize>();
    counts[..11]
        .iter()
        .position(|&n| n * 2 > total)
        .map(|i| i as u32)
}

impl Chat {
    pub(super) fn parse(v: &Value) -> Option<Self> {
        let req: Self = parse(v)?;
        if !text::safe(&req.user_query, 1000)
            || !(0.5..=2.0).contains(&req.pace)
            || req
                .tts_model
                .as_deref()
                .is_some_and(|m| !matches!(m, "bulbul:v3" | "bulbul:v4-flash"))
        {
            return None;
        }
        if let Some(id) = &req.speaker_id {
            let voice = catalog::voices()
                .iter()
                .find(|voice| voice.id == id && voice.model != "cloned")?;
            if req.tts_model.as_ref().is_some_and(|m| voice.model != m) {
                return None;
            }
        }
        Some(req)
    }

    /// Choose an output language without modifying the user's saved language.
    pub fn reply_locale(&self) -> String {
        let q = self.user_query.to_lowercase();
        let directed = [" in ", " into ", " में", " mein", "তে ", "বাংলায়", "বাংলায়"]
            .iter()
            .any(|term| q.contains(term));
        if !self.auto_language && !directed {
            return self.locale.tag().to_owned();
        }
        let preferred = if self.auto_language
            && self.user_query.chars().any(|c| c.is_ascii_alphabetic())
            && self
                .user_query
                .chars()
                .all(|c| c.is_ascii() || !c.is_alphabetic())
        {
            "en-IN"
        } else {
            self.locale.tag()
        };
        assistant::reply_language(&self.user_query, preferred)
    }

    /// Provider messages from a completed Prism and constrained conversation call.
    pub fn completion(&self, decision: &Value, reply: &Value) -> Option<Value> {
        let choice = decision.pointer("/answers/route/choice")?.as_str()?;
        let risk = decision.pointer("/answers/involves_money/noul")?.as_f64()?;
        if !(0.0..=1.0).contains(&risk) {
            return None;
        }
        let content = completion_json(reply, 12000)?;
        self.response(
            &json!({"ok":true,"targetRoute":choice,"replyText":content["reply_text"],
            "nativeSpokenText":content["native_spoken_text"],"safetyPause":risk>0.75}),
        )
    }

    pub(super) fn response(&self, v: &Value) -> Option<Value> {
        if v["ok"] != true {
            return None;
        }
        let text = v["replyText"].as_str()?.trim();
        if !text::safe_long(text, 4500) {
            return None;
        }
        let route = v["targetRoute"].as_str()?;
        let action = shortcut(route)?;
        let pause = v["safetyPause"].as_bool()? || self.user_query.contains('₹');
        let spoken = v["nativeSpokenText"].as_str().unwrap_or_default().trim();
        // A model's output is data. Inspect its script without treating quoted
        // language directions in that output as a new user instruction.
        let consistent = text::safe(spoken, 470)
            && speech_script(text).is_some_and(|script| speech_script(spoken) == Some(script));
        let speech = if text::fits(text, 470) {
            text.to_string()
        } else if consistent {
            spoken.to_string()
        } else {
            let start = take_units(text, 460);
            match start.rfind(['.', '?', '!', '।']) {
                Some(i) => start[..i].to_owned() + &start[i..].chars().next()?.to_string(),
                None => format!("{}…", start.trim_end()),
            }
        };
        let audio = if self.want_tts && !pause && spoken == speech {
            wav(&v["audioBase64"])
        } else {
            None
        };
        Some(json!({"ok":true,"replyText":text,"nativeSpokenText":speech,
            "targetRoute":route,"suggestedQuickAction":if pause {""}else{action},
            "safetyPause":pause,"audioBase64":audio}))
    }
}

pub(super) fn take_units(s: &str, limit: usize) -> &str {
    let mut units = 0;
    for (idx, c) in s.char_indices() {
        units += c.len_utf16();
        if units > limit {
            return &s[..idx];
        }
    }
    s
}

impl Translation {
    pub(super) fn parse(v: &Value) -> Option<Self> {
        let q: Self = parse(v)?;
        (text::safe(
            &q.text,
            if q.locale.speech_supported() {
                950
            } else {
                1900
            },
        ) && q.text.chars().any(|c| c.is_ascii_alphabetic())
            && (!q.with_audio || q.locale.speech_supported()))
        .then_some(q)
    }
    pub fn provider_fields(&self) -> Value {
        let mut fields = json!({"input":self.text,"target_language_code":self.locale,
            "source_language_code":"en-IN","model":"sarvam-translate:v1"});
        if self.locale.speech_supported() {
            fields["model"] = json!("mayura:v1");
            fields["mode"] = json!("modern-colloquial");
            fields["source_language_code"] = json!("auto");
        }
        fields
    }
    pub(super) fn response(&self, v: &Value) -> Option<Value> {
        let translated = v["indicScript"].as_str()?;
        let model = self.provider_fields()["model"].clone();
        if v["englishPrompt"] != self.text
            || v["translationModel"] != model
            || !text::safe(translated, 2048)
            || !self.locale.has_script(translated)
            || (self.locale != Locale::ENGLISH
                && self.text.trim().eq_ignore_ascii_case(translated.trim()))
        {
            return None;
        }
        let roman = v["romanPhonetic"]
            .as_str()
            .filter(|s| {
                self.locale.speech_supported()
                    && text::safe(s, 2048)
                    && s.chars().any(|c| c.is_ascii_alphabetic())
                    && !s.trim().eq_ignore_ascii_case(self.text.trim())
                    && s.trim() != translated.trim()
            })
            .unwrap_or_default();
        Some(
            json!({"englishPrompt":self.text,"indicScript":translated,"romanPhonetic":roman,
            "translationModel":model,"audioBase64":if self.with_audio {wav(&v["audioBase64"])}else{None}}),
        )
    }
}

impl Plan {
    pub(super) fn parse(v: &Value) -> Option<Self> {
        let q: Self = parse(v)?;
        text::exercise(&q.task_title, 1200).then_some(q)
    }

    pub(super) fn response(&self, v: &Value) -> Option<Value> {
        let plan: Steps = parse(v)?;
        if !plan.ok
            || !text::exercise(&plan.summary, 200)
            || !text::distinct(plan.steps.iter().map(|item| item.title.as_str()))
        {
            return None;
        }
        for (i, s) in plan.steps.iter().enumerate() {
            if s.step as usize != i + 1
                || !text::exercise(&s.title, 180)
                || s.title.chars().count() < 3
                || !text::safe(&s.duration, 32)
                || !s.duration.chars().any(char::is_numeric)
                || !text::exercise(&s.artifact, 180)
            {
                return None;
            }
        }
        serde_json::to_value(plan).ok()
    }
}

#[derive(Serialize, Debug, PartialEq)]
pub struct Multipart {
    pub endpoint: &'static str,
    pub fields: Value,
}

/// Metadata only. The caller must already have authority for the original audio.
/// The relay does not accept or synthesize microphone bytes.
pub fn transcription(locale: &str, strict: bool) -> Option<Multipart> {
    let code = if !strict || matches!(locale, "auto" | "unknown") {
        "unknown"
    } else {
        Locale::parse(locale)?.tag()
    };
    Some(Multipart {
        endpoint: "/speech-to-text",
        fields: json!({"model":"saaras:v4","mode":"codemix","language_code":code}),
    })
}

pub fn dictation(locale: &str, context: Option<&str>) -> Option<Multipart> {
    let lang = Locale::parse(locale)?.tag();
    let mut fields = json!({"model":"dictate-v1","language_code":if lang=="od-IN"{"or-IN"}else{lang},
        "style":json!({"preset":"clean","rules":"Fix punctuation, remove filler words, keep natural Indian tone."}).to_string()});
    if let Some(s) = context {
        if !text::safe(s, 1000) {
            return None;
        }
        fields["context"] = Value::String(json!({"text":s}).to_string());
    }
    Some(Multipart {
        endpoint: "/v2/dictate",
        fields,
    })
}

pub fn dictation_text(response: &Value) -> Option<String> {
    if response["ok"] != true {
        return None;
    }
    let raw = response["text"]
        .as_str()
        .filter(|s| !s.trim().is_empty())
        .or_else(|| response["transcript"].as_str())?;
    text::safe(raw, 2048).then(|| text::clean(raw))
}
