//! Device-local authorization-code flow. Never consume credentials from a link.
//! Only the pinned Supabase HTTPS endpoint can supply a new or renewed session.
#![forbid(unsafe_code)]
mod answer;
pub mod flow;

use base64::{Engine, engine::general_purpose::URL_SAFE_NO_PAD};
use serde::Deserialize;
use serde_json::json;
use sha2::{Digest, Sha256};
use std::time::Duration;
use zeroize::{Zeroize, Zeroizing};

const PROJECT: &str = "https://rxtwlaxkkmbhjfrldchi.supabase.co";
const PUBLIC: &str = include_str!("../../../public/supabase-key.txt");
const CALLBACK: &str = "https://goldenskaraoke.in/auth/callback";
const APP_CALLBACK: &str = "goldensankalp://auth/callback";
const MAX_BODY: usize = 65_536;
const LIFETIME: u64 = 300;

#[derive(Debug, Copy, Clone, PartialEq, Eq)]
pub enum Failure {
    Unavailable,
    Interrupted,
    Expired,
    Rejected,
    Cancelled,
}
impl Failure {
    pub fn message(self) -> &'static str {
        match self {
            Self::Unavailable => {
                "Google sign-in is unavailable. Check your connection and try again."
            }
            Self::Interrupted => "Couldn’t open secure storage. Unlock the device and try again.",
            Self::Expired => "The sign-in link expired. Start again.",
            Self::Rejected => "Couldn’t verify that sign-in. Start again with Google.",
            Self::Cancelled => "Sign-in cancelled. You can try again.",
        }
    }
}

pub struct Pending {
    verifier: Zeroizing<String>,
    started: u64,
}

impl Pending {
    pub fn begin(now: u64) -> Result<Self, Failure> {
        let mut random = Zeroizing::new([0u8; 32]);
        getrandom::getrandom(random.as_mut()).map_err(|_| Failure::Unavailable)?;
        Ok(Self {
            verifier: Zeroizing::new(URL_SAFE_NO_PAD.encode(random.as_slice())),
            started: now,
        })
    }
    /// Only pass this value to the device's authenticated, encrypted storage.
    pub fn seal_input(&self) -> Zeroizing<String> {
        Zeroizing::new(format!("{}:{}", self.started, &*self.verifier))
    }
    pub fn restore(value: &str, now: u64) -> Option<Self> {
        let (started, verifier) = value.split_once(':')?;
        let started = started.parse::<u64>().ok()?;
        if now.checked_sub(started)? >= LIFETIME || !opaque(verifier, 43, 43) {
            return None;
        }
        Some(Self {
            verifier: Zeroizing::new(verifier.into()),
            started,
        })
    }
    pub fn expires(&self) -> u64 {
        self.started.saturating_add(LIFETIME)
    }
    pub fn url(&self) -> String {
        let challenge = URL_SAFE_NO_PAD.encode(Sha256::digest(self.verifier.as_bytes()));
        format!(
            "{PROJECT}/auth/v1/authorize?provider=google&redirect_to=https%3A%2F%2Fgoldenskaraoke.in%2Fauth%2Fcallback&scopes=openid%20email%20profile&prompt=select_account&code_challenge_method=s256&code_challenge={challenge}"
        )
    }
    /// Consume this attempt before any exchange. The code is useful only to
    /// the installation holding this particular verifier.
    pub fn finish(self, link: &str, now: u64) -> Result<Grant, Failure> {
        if now < self.started || now >= self.expires() {
            return Err(Failure::Expired);
        }
        let code = callback(link)?;
        Ok(Grant {
            body: Zeroizing::new(format!(
                r#"{{"auth_code":"{}","code_verifier":"{}"}}"#,
                code, &*self.verifier
            )),
            mode: Mode::Exchange,
            expected: None,
        })
    }
}

fn opaque(s: &str, min: usize, max: usize) -> bool {
    (min..=max).contains(&s.len())
        && s.bytes()
            .all(|x| x.is_ascii_alphanumeric() || matches!(x, b'-' | b'_'))
}
fn callback(link: &str) -> Result<&str, Failure> {
    if link.len() > 2048 || link.chars().any(|c| c.is_whitespace() || c.is_control()) {
        return Err(Failure::Rejected);
    }
    let (base, query) = link.split_once('?').ok_or(Failure::Rejected)?;
    if !matches!(
        base,
        CALLBACK | APP_CALLBACK | "https://goldenskaraoke.in/auth/callback/"
    ) {
        return Err(Failure::Rejected);
    }
    let query = query.strip_suffix('#').unwrap_or(query);
    if query.starts_with("error=") {
        return Err(Failure::Cancelled);
    }
    query
        .strip_prefix("code=")
        .filter(|c| opaque(c, 16, 256))
        .ok_or(Failure::Rejected)
}
#[derive(Clone, Copy)]
enum Mode {
    Exchange,
    Renew,
}
pub struct Grant {
    mode: Mode,
    expected: Option<String>,
    body: Zeroizing<String>,
}
fn valid_id(id: &str) -> bool {
    id.len() == 36
        && id.bytes().enumerate().all(|(i, b)| {
            if matches!(i, 8 | 13 | 18 | 23) {
                b == b'-'
            } else {
                b.is_ascii_hexdigit()
            }
        })
        && id != "00000000-0000-0000-0000-000000000000"
}
#[derive(Deserialize)]
struct Saved {
    user_id: String,
    refresh_token: String,
}
impl Drop for Saved {
    fn drop(&mut self) {
        self.refresh_token.zeroize();
    }
}
impl Grant {
    pub fn renew(value: &str) -> Result<Self, Failure> {
        if value.len() > 9000 {
            return Err(Failure::Rejected);
        }
        let parsed: Saved = serde_json::from_str(value).map_err(|_| Failure::Rejected)?;
        if !valid_id(&parsed.user_id) || !token(&parsed.refresh_token) {
            return Err(Failure::Rejected);
        }
        Ok(Self {
            mode: Mode::Renew,
            expected: Some(parsed.user_id.clone()),
            body: Zeroizing::new(json!({"refresh_token":parsed.refresh_token}).to_string()),
        })
    }
}
fn token(t: &str) -> bool {
    (12..=8192).contains(&t.len()) && t.bytes().all(|x| x.is_ascii_graphic())
}

pub struct Session {
    pub user_id: String,
    pub email: String,
    pub expires: u64,
    access: Zeroizing<String>,
    refresh: Zeroizing<String>,
}

impl Session {
    pub fn seal_input(&self) -> Zeroizing<String> {
        Zeroizing::new(json!({"user_id":self.user_id,"refresh_token":&*self.refresh}).to_string())
    }
    pub fn renewal(&self) -> Result<Grant, Failure> {
        Grant::renew(&self.seal_input())
    }
}

#[derive(Deserialize)]
struct Reply {
    access_token: String,
    refresh_token: String,
    token_type: String,
    expires_in: u64,
    user: User,
}
#[derive(Deserialize)]
struct User {
    id: String,
    email: String,
    email_confirmed_at: Option<String>,
    app_metadata: Providers,
    #[serde(default)]
    is_anonymous: bool,
}
#[derive(Deserialize)]
struct Providers {
    provider: String,
    #[serde(default)]
    providers: Vec<String>,
}
fn parse_reply(body: &[u8], expected: Option<&str>, now: u64) -> Result<Session, Failure> {
    let Reply {
        access_token,
        refresh_token,
        token_type,
        expires_in,
        user,
    } = serde_json::from_slice(body).map_err(|_| Failure::Rejected)?;
    let access = Zeroizing::new(access_token);
    let refresh = Zeroizing::new(refresh_token);
    if !token(&access)
        || !token(&refresh)
        || !token_type.eq_ignore_ascii_case("bearer")
        || !(60..=86_400).contains(&expires_in)
        || !valid_id(&user.id)
        || expected.is_some_and(|id| id != user.id)
        || user.is_anonymous
        || user.email_confirmed_at.is_none_or(|s| s.is_empty())
        || (user.app_metadata.provider != "google"
            && !user.app_metadata.providers.iter().any(|p| p == "google"))
        || user.email.len() > 320
        || !user.email.contains('@')
        || user
            .email
            .chars()
            .any(|c| c.is_control() || c.is_whitespace())
    {
        return Err(Failure::Rejected);
    }
    Ok(Session {
        user_id: user.id,
        email: user.email,
        expires: now.saturating_add(expires_in),
        access,
        refresh,
    })
}

fn client() -> Result<reqwest::Client, Failure> {
    if !PUBLIC.trim().starts_with("sb_publishable_") {
        return Err(Failure::Unavailable);
    }
    reqwest::Client::builder()
        .https_only(true)
        .retry(reqwest::retry::never())
        .redirect(reqwest::redirect::Policy::none())
        .timeout(Duration::from_secs(18))
        .connect_timeout(Duration::from_secs(8))
        .build()
        .map_err(|_| Failure::Unavailable)
}
fn runtime() -> Result<tokio::runtime::Runtime, Failure> {
    tokio::runtime::Builder::new_current_thread()
        .enable_all()
        .build()
        .map_err(|_| Failure::Unavailable)
}
impl Grant {
    fn path(&self) -> &'static str {
        match self.mode {
            Mode::Exchange => "/auth/v1/token?grant_type=pkce",
            Mode::Renew => "/auth/v1/token?grant_type=refresh_token",
        }
    }
    /// Run on a worker thread. There is no caller-provided URL or authorization header.
    pub fn exchange(mut self, now: u64, valid: impl Fn() -> bool) -> Result<Session, Failure> {
        let rt = runtime()?;
        let result = rt.block_on(cancel_on_change(&valid, async {
            let client = client()?;
            if !valid() {
                return Err(Failure::Cancelled);
            }
            let mut response = client
                .post(format!("{PROJECT}{}", self.path()))
                .header("apikey", PUBLIC.trim())
                .header("Content-Type", "application/json")
                .body(std::mem::take(&mut *self.body))
                .send()
                .await
                .map_err(|_| Failure::Unavailable)?;
            let status = response.status();
            if status.as_u16() == 429 || status.is_server_error() {
                return Err(Failure::Unavailable);
            }
            if !status.is_success() {
                return Err(Failure::Rejected);
            }
            let mut reply = Zeroizing::new(Vec::new());
            while let Some(data) = response.chunk().await.map_err(|_| Failure::Unavailable)? {
                if reply.len() + data.len() > MAX_BODY {
                    return Err(Failure::Rejected);
                }
                reply.extend_from_slice(&data);
            }
            parse_reply(&reply, self.expected.as_deref(), now)
        }));
        rt.shutdown_timeout(Duration::from_millis(25));
        result
    }
}

// Poll the same future throughout. A timeout tick must never resend an OAuth grant.
async fn cancel_on_change<T>(
    valid: impl Fn() -> bool,
    task: impl std::future::Future<Output = Result<T, Failure>>,
) -> Result<T, Failure> {
    let mut task = std::pin::pin!(task);
    while valid() {
        if let Ok(result) = tokio::time::timeout(Duration::from_millis(40), task.as_mut()).await {
            if valid() {
                return result;
            }
            break;
        }
    }
    Err(Failure::Cancelled)
}
impl Session {
    /// Device logout clears local state before requesting revocation. Other
    /// installations must keep their sessions.
    pub fn end(self) -> Result<(), Failure> {
        runtime()?.block_on(async {
            let result = client()?
                .post(format!("{PROJECT}/auth/v1/logout?scope=local"))
                .header("apikey", PUBLIC.trim())
                .bearer_auth(&*self.access)
                .send()
                .await
                .map_err(|_| Failure::Unavailable)?;
            if result.status().is_success() {
                Ok(())
            } else {
                Err(Failure::Unavailable)
            }
        })
    }
}

#[cfg(test)]
mod tests;
