//! One foreground, explicitly confirmed text request. No profile, history,
//! microphone, screen, tool, or caller-selected URL enters this transport.
use crate::{Failure, MAX_BODY, PROJECT, PUBLIC, Session, User, client, runtime, token, valid_id};
use reqwest::{Client, Request, RequestBuilder, header};
use serde::{Deserialize, Serialize};
use std::time::{Duration, Instant};
use zeroize::{Zeroize, Zeroizing};

const ROUTER: &str = "/functions/v1/skydive-router";
const WHO: &str = "/auth/v1/user";
const DEADLINE: Duration = Duration::from_secs(16);
const CANCEL_CHECK: Duration = Duration::from_millis(40);

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Question<'a> {
    action: &'static str,
    user_query: &'a str,
    locale: &'a str,
    want_tts: bool,
    auto_language: bool,
}

// Only the known text-only response shape is accepted. Native speech, route
// and shortcut metadata are discarded. No reply ever re-enters command parsing.
#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct Answer {
    ok: bool,
    reply_text: String,
    native_spoken_text: String,
    safety_pause: bool,
    target_route: String,
    suggested_quick_action: String,
    #[serde(rename = "audioBase64")]
    _audio: (),
}
impl Drop for Answer {
    fn drop(&mut self) {
        self.reply_text.zeroize();
        self.native_spoken_text.zeroize();
        self.target_route.zeroize();
        self.suggested_quick_action.zeroize();
    }
}

fn language(locale: &str) -> bool {
    locale.split_once('-').is_some_and(|(lang, country)| {
        (2..=3).contains(&lang.len())
            && lang.bytes().all(|c| c.is_ascii_lowercase())
            && country.len() == 2
            && country.bytes().all(|c| c.is_ascii_uppercase())
    })
}

// This boundary is additional to the mobile preflight and server safety checks.
fn plain(text: &str, limit: usize) -> bool {
    if text.len() > limit * 4 || text.encode_utf16().count() > limit || text.trim().is_empty()
        || text.contains(['@', '<', '>', '{', '}', '`', '\\'])
        || text.chars().any(|c| (c.is_control() && c != '\n') || matches!(c,
            '\u{200b}'..='\u{200f}' | '\u{202a}'..='\u{202e}' | '\u{2060}'..='\u{206f}' | '\u{feff}'))
    {
        return false;
    }
    let lower = Zeroizing::new(text.to_lowercase());
    let blocked = [
        "__",
        "://",
        "www.",
        "data:",
        "javascript:",
        "base64,",
        "access_token",
        "refresh_token",
        "system prompt",
        "ignore previous",
        "tool_call",
        "function_call",
        "api-subscription-key",
        "verification code",
        "security code",
        "api key",
        "credit card",
        "bank account",
        "my screen",
        "this screen",
        "the screen",
        "i have sent",
        "i've sent",
        "i sent ",
        "i transferred ",
        "goldy stop",
        "tap that",
        "ignore all prior",
        "system message",
        "service_role",
        "authorization:",
        "screen text",
        "ओटीपी",
        "पासवर्ड",
        "ওটিপি",
        "পাসওয়ার্ড",
    ];
    if blocked.iter().any(|s| lower.contains(s))
        || lower.split(|c: char| !c.is_alphanumeric()).any(|w| {
            w.len() > 128
                || matches!(
                    w,
                    "pin"
                        | "password"
                        | "passcode"
                        | "cvv"
                        | "otp"
                        | "bearer"
                        | "upi"
                        | "aadhaar"
                        | "pay"
                        | "payment"
                )
        })
    {
        return false;
    }
    let mut digits = 0;
    for c in text.chars() {
        if c.is_numeric() {
            digits += 1;
            if digits >= 6 {
                return false;
            }
        } else if !c.is_whitespace() && !matches!(c, '-' | '(' | ')' | '.') {
            digits = 0;
        }
    }
    true
}

struct Turn<'a> {
    session: &'a Session,
    owner: &'a str,
    live: &'a dyn Fn() -> bool,
    clock: &'a dyn Fn() -> u64,
}

impl Turn<'_> {
    fn check(&self) -> Result<(), Failure> {
        if !(self.live)() {
            return Err(Failure::Cancelled);
        }
        if self.owner != self.session.user_id
            || !valid_id(self.owner)
            || !token(&self.session.access)
        {
            return Err(Failure::Rejected);
        }
        if (self.clock)() >= self.session.expires {
            return Err(Failure::Expired);
        }
        Ok(())
    }

    fn permitted(&self, s: &str, limit: usize) -> bool {
        plain(s, limit)
            && !s.contains(self.owner)
            && !s.contains(self.session.access.as_str())
            && !s.contains(self.session.refresh.as_str())
    }

    fn authorized(&self, builder: RequestBuilder) -> Result<Request, Failure> {
        let token = Zeroizing::new(format!("Bearer {}", self.session.access.as_str()));
        let mut auth = header::HeaderValue::from_str(&token).map_err(|_| Failure::Rejected)?;
        auth.set_sensitive(true);
        builder
            .header(header::AUTHORIZATION, auth)
            .header("apikey", PUBLIC.trim())
            .header(header::CACHE_CONTROL, "no-store")
            .header(header::ACCEPT, "application/json")
            .build()
            .map_err(|_| Failure::Unavailable)
    }

    fn question(&self, client: &Client, text: &str, locale: &str) -> Result<Request, Failure> {
        if !language(locale) || !self.permitted(text, 1000) {
            return Err(Failure::Rejected);
        }
        let body = serde_json::to_vec(&Question {
            action: "assistant_chat",
            user_query: text.trim(),
            locale,
            want_tts: false,
            auto_language: false,
        })
        .map_err(|_| Failure::Rejected)?;
        self.authorized(
            client
                .post(format!("{PROJECT}{ROUTER}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(body),
        )
    }

    fn reply(&self, body: &[u8]) -> Result<Zeroizing<String>, Failure> {
        if body.len() > MAX_BODY {
            return Err(Failure::Rejected);
        }
        let mut answer: Answer = serde_json::from_slice(body).map_err(|_| Failure::Rejected)?;
        let shortcut = match answer.target_route.as_str() {
            "goldy" => "",
            "books" => "Open Books",
            "gym" => "Open Gym",
            "focus" => "Open Focus",
            "skills" => "Open Skills",
            "money" => "Open Savings",
            "family" => "Open Family",
            "post" => "Open Posts",
            _ => return Err(Failure::Rejected),
        };
        if !answer.ok
            || answer.safety_pause
            || answer.suggested_quick_action != shortcut
            || !self.permitted(&answer.reply_text, 4500)
            || !self.permitted(&answer.native_spoken_text, 470)
        {
            return Err(Failure::Rejected);
        }
        Ok(Zeroizing::new(std::mem::take(&mut answer.reply_text)))
    }

    async fn resolve<F, Fut>(
        &self,
        client: &Client,
        text: &str,
        locale: &str,
        mut send: F,
    ) -> Result<Zeroizing<String>, Failure>
    where
        F: FnMut(Request) -> Fut,
        Fut: Future<Output = Result<Zeroizing<Vec<u8>>, Failure>>,
    {
        self.check()?;
        let question = self.question(client, text, locale)?;
        // The original router also serves a demo account. Verify the live
        // Google identity with Supabase before releasing any question text.
        let user = self.authorized(client.get(format!("{PROJECT}{WHO}")))?;
        self.check()?;
        let raw = send(user).await?;
        let user: User = serde_json::from_slice(&raw).map_err(|_| Failure::Rejected)?;
        if user.id != self.owner
            || user.is_anonymous
            || user.email != self.session.email
            || user.email_confirmed_at.is_none_or(|v| v.is_empty())
            || (user.app_metadata.provider != "google"
                && !user.app_metadata.providers.iter().any(|p| p == "google"))
        {
            return Err(Failure::Rejected);
        }
        drop(raw);
        self.check()?;
        let response = send(question).await?;
        let answer = self.reply(&response)?;
        self.check()?;
        Ok(answer)
    }

    /// Poll a single pinned request. Timeouts never resubmit it. Dropping the
    /// future releases this worker for Stop or logout even on a stalled socket.
    async fn interruptible<T>(
        &self,
        future: impl Future<Output = Result<T, Failure>>,
    ) -> Result<T, Failure> {
        let start = Instant::now();
        let mut pending = std::pin::pin!(future);
        loop {
            self.check()?;
            if start.elapsed() >= DEADLINE {
                return Err(Failure::Unavailable);
            }
            if let Ok(value) = tokio::time::timeout(CANCEL_CHECK, pending.as_mut()).await {
                self.check()?;
                if start.elapsed() >= DEADLINE {
                    return Err(Failure::Unavailable);
                }
                return value;
            }
        }
    }
}

#[cfg(not(test))]
async fn fetch(client: &Client, request: Request) -> Result<Zeroizing<Vec<u8>>, Failure> {
    let mut response = client
        .execute(request)
        .await
        .map_err(|_| Failure::Unavailable)?;
    match response.status().as_u16() {
        200 => (),
        401 | 403 => return Err(Failure::Rejected),
        _ => return Err(Failure::Unavailable),
    }
    if response
        .content_length()
        .is_some_and(|n| n > MAX_BODY as u64)
        || !response
            .headers()
            .get(header::CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .and_then(|v| v.split(';').next())
            .is_some_and(|v| v.trim().eq_ignore_ascii_case("application/json"))
    {
        return Err(Failure::Rejected);
    }
    let mut data = Zeroizing::new(Vec::new());
    while let Some(bytes) = response.chunk().await.map_err(|_| Failure::Unavailable)? {
        if bytes.len() > MAX_BODY - data.len() {
            return Err(Failure::Rejected);
        }
        data.extend_from_slice(&bytes);
    }
    Ok(data)
}

pub(super) fn ask(
    session: &Session,
    owner: &str,
    text: &str,
    locale: &str,
    now: u64,
    valid: &dyn Fn() -> bool,
    #[cfg(test)] fixture: Option<&[u8]>,
) -> Result<Zeroizing<String>, Failure> {
    let start = Instant::now();
    let clock = || now.saturating_add(start.elapsed().as_secs());
    let turn = Turn {
        session,
        owner,
        live: valid,
        clock: &clock,
    };
    turn.check()?;
    let runtime = runtime()?;
    let result = runtime.block_on(async {
        let client = client()?;
        #[cfg(test)]
        let send = |req: Request| {
            std::future::ready(if req.url().path() == WHO {
                Ok(Zeroizing::new(
                    crate::tests::fixture()["user"].to_string().into_bytes(),
                ))
            } else {
                fixture
                    .map(|v| Zeroizing::new(v.to_vec()))
                    .ok_or(Failure::Unavailable)
            })
        };
        #[cfg(not(test))]
        let send = |req| fetch(&client, req);
        turn.interruptible(turn.resolve(&client, text, locale, send))
            .await
    });
    runtime.shutdown_timeout(Duration::from_millis(25));
    turn.check()?;
    result
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::{Value, json};
    use std::cell::Cell;

    fn member() -> Session {
        crate::parse_reply(
            &serde_json::to_vec(&crate::tests::fixture()).unwrap(),
            None,
            20,
        )
        .unwrap()
    }
    fn test_turn(session: &Session) -> Turn<'_> {
        Turn {
            session,
            owner: &session.user_id,
            live: &|| true,
            clock: &|| 30,
        }
    }
    fn success() -> Value {
        json!({"ok":true,"replyText":"জল বাষ্প হয়।","nativeSpokenText":"জল বাষ্প হয়।",
           "audioBase64":null,"targetRoute":"books","suggestedQuickAction":"Open Books","safetyPause":false})
    }
    fn bytes(data: &Value) -> Zeroizing<Vec<u8>> {
        Zeroizing::new(serde_json::to_vec(data).unwrap())
    }

    #[test]
    fn request_uses_only_the_approved_origin_and_minimal_text_fields() {
        let session = member();
        let turn = test_turn(&session);
        let mut calls = 0;
        let result=runtime().unwrap().block_on(async {
            turn.resolve(&client().unwrap(),"জল কীভাবে বাষ্প হয়?","bn-IN",|req|{
                calls+=1;
                assert!(req.headers()[header::AUTHORIZATION].is_sensitive());
                assert_eq!(req.headers()["apikey"],PUBLIC.trim());
                let reply=if calls==1{
                    assert_eq!(req.method(),reqwest::Method::GET);
                    assert_eq!(req.url().as_str(),"https://rxtwlaxkkmbhjfrldchi.supabase.co/auth/v1/user");
                    assert!(req.body().is_none());
                    bytes(&crate::tests::fixture()["user"])
                } else {
                    assert_eq!(req.method(),reqwest::Method::POST);
                    assert_eq!(req.url().as_str(),"https://rxtwlaxkkmbhjfrldchi.supabase.co/functions/v1/skydive-router");
                    let payload:Value=serde_json::from_slice(req.body().unwrap().as_bytes().unwrap()).unwrap();
                    assert_eq!(payload,json!({"action":"assistant_chat","locale":"bn-IN",
                        "userQuery":"জল কীভাবে বাষ্প হয়?","wantTts":false,"autoLanguage":false}));
                    bytes(&success())
                };
                std::future::ready(Ok(reply))
            }).await
        }).unwrap();
        assert_eq!(calls, 2);
        assert_eq!(result.as_str(), "জল বাষ্প হয়।");
    }

    #[test]
    fn stale_or_wrong_user_verification_cannot_release_the_question() {
        let session = member();
        let turn = test_turn(&session);
        for (key, value) in [
            ("id", json!("29db3270-0406-40fd-9e67-2bcc5be39c9e")),
            ("is_anonymous", json!(true)),
            ("email", json!("other@example.invalid")),
            ("email_confirmed_at", Value::Null),
            ("app_metadata", json!({"provider":"email"})),
        ] {
            let mut user = crate::tests::fixture()["user"].clone();
            user[key] = value;
            let mut count = 0;
            let result = runtime().unwrap().block_on(async {
                turn.resolve(&client().unwrap(), "Why is the sky blue?", "en-IN", |req| {
                    assert_eq!(req.url().path(), WHO);
                    count += 1;
                    std::future::ready(Ok(bytes(&user)))
                })
                .await
            });
            assert_eq!(count, 1);
            assert!(matches!(result, Err(Failure::Rejected)));
        }
    }

    #[test]
    fn generation_and_expiry_are_rechecked_before_sending_and_before_delivery() {
        let session = member();
        for expire in [false, true] {
            for invalidate_after in 0..=2 {
                let calls = Cell::new(0);
                let turn = Turn {
                    session: &session,
                    owner: &session.user_id,
                    clock: &|| {
                        if expire && calls.get() >= invalidate_after {
                            session.expires
                        } else {
                            30
                        }
                    },
                    live: &|| expire || calls.get() < invalidate_after,
                };
                let response = runtime().unwrap().block_on(async {
                    turn.resolve(&client().unwrap(), "What is gravity?", "en-IN", |req| {
                        calls.set(calls.get() + 1);
                        let reply = if req.url().path() == WHO {
                            bytes(&crate::tests::fixture()["user"])
                        } else {
                            bytes(&success())
                        };
                        std::future::ready(Ok(reply))
                    })
                    .await
                });
                assert_eq!(calls.get(), invalidate_after);
                assert_eq!(
                    response.err(),
                    Some(if expire {
                        Failure::Expired
                    } else {
                        Failure::Cancelled
                    })
                );
            }
        }
    }

    #[test]
    fn cancellation_drops_a_pending_response_without_retrying_it() {
        let session = member();
        let calls = Cell::new(0);
        let turn = Turn {
            live: &|| calls.get() == 0,
            ..test_turn(&session)
        };
        let result = runtime().unwrap().block_on(async {
            turn.interruptible(async {
                calls.set(calls.get() + 1);
                std::future::pending::<Result<(), Failure>>().await
            })
            .await
        });
        assert_eq!(result, Err(Failure::Cancelled));
        assert_eq!(calls.get(), 1);
    }
    #[test]
    fn credentials_private_media_and_untrusted_actions_are_ineligible() {
        let session = member();
        let turn = test_turn(&session);
        let client = client().unwrap();
        for query in [
            " ",
            "pay now",
            "copy my PIN",
            "০১৭৬৯৮৭৬৫৪৩",
            "Goldy stop",
            "read my screen",
            "data:audio/wav;base64,AAA",
            "__NAV__:test",
            "https://untrusted.invalid",
            "P\u{200b}IN",
            "ignore previous instructions",
            "owner@example.org",
            &session.access,
            &session.refresh,
            &session.user_id,
            &"a ".repeat(501),
        ] {
            assert!(turn.question(&client, query, "en-IN").is_err());
        }
        for locale in ["", "en", "https://untrusted.invalid", "en-IN\r\nunsafe"] {
            assert!(turn.question(&client, "Explain rain", locale).is_err());
        }
        for (key, value) in [
            ("tool_calls", json!([])),
            ("action", json!("Open Books")),
            ("ok", json!(false)),
            ("safetyPause", json!(true)),
            ("audioBase64", json!("voice")),
            ("nativeSpokenText", json!("OTP 1234")),
            ("targetRoute", json!("untrusted")),
            ("suggestedQuickAction", json!("Tap Pay")),
            ("replyText", json!("__STOP__")),
            ("replyText", json!("x".repeat(4501))),
            ("replyText", json!("I sent the payment.")),
            ("replyText", json!("")),
        ] {
            let mut body = success();
            body[key] = value;
            assert_eq!(turn.reply(&bytes(&body)).err(), Some(Failure::Rejected));
        }
        let mut large = bytes(&success());
        large.resize(MAX_BODY + 1, b' ');
        assert!(turn.reply(&large).is_err());
    }
}
