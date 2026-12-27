//! Local validation for the non-JSON Edge functions. No endpoint is opened,
//! no identity established, and no media uploaded by these helpers.
use super::{Value, json, media::take_units, routine, text};

/// Validate the reviewed JPEG container at the same limit as the one-page reader.
/// Reject metadata before the first scan. The phone must still decode, re-encode
/// and obtain explicit review of the image before it reaches this boundary.
pub fn page_language(
    content_type: &str,
    consent: &str,
    locale: &str,
    jpeg: &[u8],
) -> Option<&'static str> {
    if content_type != "image/jpeg"
        || consent != "reviewed-public-book-page-v1"
        || !(1024..=1_500_000).contains(&jpeg.len())
        || !jpeg.starts_with(&[255, 216])
        || !jpeg.ends_with(&[255, 217])
    {
        return None;
    }
    let mut pos = 2;
    let mut sized = false;
    while pos + 9 < jpeg.len() {
        let marker = jpeg[pos + 1];
        let len = u16::from_be_bytes([jpeg[pos + 2], jpeg[pos + 3]]) as usize;
        if jpeg[pos] != 255
            || len < 2
            || pos + 2 + len >= jpeg.len()
            || matches!(marker, 0xe1..=0xef | 0xfe)
        {
            return None;
        }
        match marker {
            0xc0 | 0xc2 => {
                let h = u16::from_be_bytes([jpeg[pos + 5], jpeg[pos + 6]]);
                let w = u16::from_be_bytes([jpeg[pos + 7], jpeg[pos + 8]]);
                if sized || len < 11 || !(200..=2048).contains(&h) || !(200..=2048).contains(&w) {
                    return None;
                }
                sized = true;
            }
            0xda => return sized.then_some(if locale == "en-IN" { "en-IN" } else { "indic" }),
            _ => {}
        }
        pos += len + 2;
    }
    None
}

fn valid_job(id: &str) -> bool {
    (8..=100).contains(&id.len())
        && id
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'_' | b'-'))
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Poll {
    Wait(u8),
    Read,
}
/// Only the ID returned by the successful parse can advance a poll or read.
pub fn page_poll(id: &str, status: &Value, attempt: u8, retry_seconds: u8) -> Option<Poll> {
    if !valid_job(id) || status["job_id"] != id || attempt >= 18 {
        return None;
    }
    match status["status"].as_str()? {
        "completed" | "partially_completed" => Some(Poll::Read),
        "pending" | "running" if retry_seconds <= 10 && attempt < 17 => {
            Some(Poll::Wait(retry_seconds.max(1)))
        }
        _ => None,
    }
}

fn strip_markup(s: &str) -> Option<String> {
    let mut plain = String::new();
    let mut tag = None;
    for c in s.chars() {
        match (tag, c) {
            (None, '<') => tag = Some(0),
            (Some(n), '>') if n > 0 => {
                tag = None;
                plain.push(' ');
            }
            (_, '<' | '>') => return None,
            (Some(n), _) if n >= 300 => return None,
            (Some(n), _) => tag = Some(n + 1),
            (None, c) => plain.push(c),
        }
    }
    tag.is_none().then(|| text::clean(&plain))
}

pub fn page_result(id: &str, result: &Value) -> Option<Value> {
    if result.to_string().len() > 512_000
        || page_poll(id, result, 0, 1)? != Poll::Read
        || result["type"] != "digitise"
    {
        return None;
    }
    let [document] = result["documents"].as_array()?.as_slice() else {
        return None;
    };
    let [page] = document["pages"].as_array()?.as_slice() else {
        return None;
    };
    let blocks = page["blocks"].as_array()?;
    if blocks.len() > 512 {
        return None;
    }
    let mut ordered = vec![];
    for block in blocks {
        let Some(raw) = block["text"].as_str() else {
            continue;
        };
        let plain = strip_markup(raw)?;
        if !plain.is_empty() {
            ordered.push((block["reading_order"].as_u64()?, plain));
        }
    }
    ordered.sort_by_key(|(order, _)| *order);
    let full = ordered
        .into_iter()
        .map(|(_, text)| text)
        .collect::<Vec<_>>()
        .join("\n\n");
    if full.is_empty() || !text::safe_long(&full, 512_000) {
        return None;
    }
    let mut digits = 0;
    for c in full.chars() {
        if c.is_numeric() {
            digits += 1;
        } else if !c.is_whitespace() && c != '-' {
            digits = 0;
        }
        if digits >= 12 {
            return None;
        }
    }
    let visible = take_units(&full, 12000);
    Some(json!({"text":visible,"partial":result["status"]!="completed"||visible.len()!=full.len()}))
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PracticeRequest {
    Availability,
    Upgrade(Option<u16>),
}

/// The authenticated Supabase handler must still verify the bearer, perform the
/// one-time quota reservation, and obtain a signed session before media starts.
pub fn practice_request(
    method: &str,
    query: bool,
    origin: bool,
    upgrade: Option<&str>,
    consent: Option<&str>,
    id: Option<&str>,
) -> Option<PracticeRequest> {
    if method != "GET" || query || origin {
        return None;
    }
    let requested = match id {
        None => None,
        Some(raw) => {
            let id = raw.parse::<u16>().ok()?;
            if id.to_string() != raw {
                return None;
            }
            routine(id)?;
            Some(id)
        }
    };
    match upgrade {
        None => Some(PracticeRequest::Availability),
        Some(v)
            if v.eq_ignore_ascii_case("websocket") && consent == Some("verified-practice-v1") =>
        {
            Some(PracticeRequest::Upgrade(requested))
        }
        _ => None,
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Event<'a> {
    Heard(&'a str),
    Caption(&'a str),
    Audio {
        format: &'a str,
        rate: u32,
        bytes: usize,
        completed: bool,
    },
    Interrupt,
    Tool,
}

#[derive(Default)]
struct Turn {
    heard: bool,
    caption: Option<String>,
    bytes: usize,
    done: bool,
}

/// A single host-owned practice session. Stores no recordings or user transcript.
/// Interrupted, expired and malformed sessions cannot be restarted.
pub struct PracticeSession {
    start_ms: u64,
    last_ms: u64,
    count: u8,
    turn: Option<Turn>,
    closed: bool,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Rejected;

impl PracticeSession {
    pub fn new(now_ms: u64) -> Self {
        Self {
            start_ms: now_ms,
            last_ms: now_ms,
            count: 0,
            turn: None,
            closed: false,
        }
    }
    pub fn cancel(&mut self) {
        self.closed = true;
        self.turn = None;
    }
    fn check(&mut self, now_ms: u64) -> bool {
        if self.closed || now_ms < self.last_ms || now_ms - self.start_ms >= 60_000 {
            self.cancel();
            return false;
        }
        self.last_ms = now_ms;
        true
    }
    /// Return the number of 20 ms PCM frames including 1.2 seconds of silence.
    pub fn begin(&mut self, now_ms: u64, pcm_bytes: usize) -> Result<usize, Rejected> {
        if !self.check(now_ms)
            || self.turn.is_some()
            || self.count >= 8
            || !(16000..=288000).contains(&pcm_bytes)
            || !pcm_bytes.is_multiple_of(2)
        {
            self.cancel();
            return Err(Rejected);
        }
        self.count += 1;
        self.turn = Some(Turn::default());
        Ok((pcm_bytes + 38_400).div_ceil(640))
    }
    /// Return a caption only after both transcripts and all PCM metadata pass.
    pub fn accept(&mut self, now_ms: u64, event: Event<'_>) -> Result<Option<String>, Rejected> {
        if !self.check(now_ms) {
            return Err(Rejected);
        }
        let Some(t) = self.turn.as_mut() else {
            self.cancel();
            return Err(Rejected);
        };
        let safe = |s: &str| {
            text::exercise(s, 800)
                && !s.to_lowercase().split_whitespace().any(|w| {
                    matches!(
                        w.trim_matches(['.', '!', '?', '।']),
                        "stop"
                            | "ruko"
                            | "रुको"
                            | "থামো"
                            | "நிறுத்து"
                            | "ఆపు"
                            | "थांब"
                            | "રોકો"
                            | "ನಿಲ್ಲಿಸು"
                            | "നിർത്തൂ"
                            | "ਰੁਕੋ"
                            | "ଅଟକ"
                    )
                })
        };
        match event {
            Event::Heard(s) if !t.heard && safe(s) => t.heard = true,
            Event::Caption(s) if t.heard && t.caption.is_none() && safe(s) => {
                t.caption = Some(s.to_owned())
            }
            Event::Audio {
                format: "audio/wav",
                rate: 16000,
                bytes,
                completed,
            } if t.heard && !t.done && bytes.is_multiple_of(2) && bytes <= 480_000 - t.bytes => {
                t.bytes += bytes;
                t.done = completed;
            }
            _ => {
                self.cancel();
                return Err(Rejected);
            }
        }
        if t.done && t.bytes > 0 && t.caption.is_some() {
            let result = t.caption.take();
            self.turn = None;
            return Ok(result);
        }
        Ok(None)
    }
}

/// Scheduled notifications are quiet from 22:00 through 05:59 in India.
/// Receives UTC whole minutes, including negative values for pre-epoch tests.
pub fn quiet_hours(utc_minutes: i64) -> bool {
    !(360..1320).contains(&((utc_minutes.rem_euclid(1440) + 330) % 1440))
}
