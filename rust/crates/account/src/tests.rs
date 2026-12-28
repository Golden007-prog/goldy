use super::*;
const ID: &str = "13ec6812-8882-4ed7-bad7-1191827f80ef";
pub(super) fn fixture() -> serde_json::Value {
    json!({"access_token":"access.placeholder.signature","refresh_token":"fixture.rotate.me","token_type":"bearer","expires_in":3600,
        "user":{"id":ID,"email":"reader@example.invalid","email_confirmed_at":"2025-01-01T00:00:00Z","is_anonymous":false,
           "app_metadata":{"provider":"google","providers":["google"]}}})
}
#[test]
fn standard_pkce_challenge_and_loopback_safe_output() {
    let attempt = Pending {
        started: 10,
        verifier: Zeroizing::new("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk".into()),
    };
    let url = attempt.url();
    assert!(url.ends_with(
        "&code_challenge_method=s256&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
    ));
    assert!(!url.contains(attempt.verifier.as_str()));
    let saved = attempt.seal_input();
    assert!(Pending::restore(&saved, 9).is_none());
    assert!(Pending::restore(&saved, 310).is_none());
    assert!(Pending::restore(&saved, 309).is_some());
    let exchange = attempt
        .finish(
            "goldensankalp://auth/callback?code=example-123456789012345",
            303,
        )
        .unwrap();
    assert_eq!(exchange.path(), "/auth/v1/token?grant_type=pkce");
    let request: serde_json::Value = serde_json::from_str(&exchange.body).unwrap();
    assert_eq!(request["auth_code"], "example-123456789012345");
    assert_eq!(request["code_verifier"], saved.split_once(':').unwrap().1);
}
#[test]
fn rejects_duplicate_wrong_origin_or_token_callbacks() {
    for link in [
        "https://goldenskaraoke.in.evil.invalid/auth/callback?code=12345678901234567",
        "goldensankalp://auth/callback?code=abcdefghijklmnop&code=abcdefghijabcdef",
        "goldensankalp://auth/callback#access_token=1234567890123456",
        "goldensankalp://auth/callback?code=abcdefghijklmnop#token=1234",
        "goldensankalp://auth/callback?code=1234",
        "goldensankalp://auth/callback?error=cancelled",
    ] {
        assert!(callback(link).is_err());
    }
    assert_ne!(
        Pending::begin(100).unwrap().url(),
        Pending::begin(100).unwrap().url()
    );
}
#[test]
fn rotation_is_owner_bound_and_never_persists_email_or_access() {
    let json = fixture().to_string();
    let session = parse_reply(json.as_bytes(), None, 0).unwrap();
    let saved = session.seal_input();
    assert!(!saved.contains("access") && !saved.contains("email") && !saved.contains("reader"));
    let grant = Grant::renew(&saved).unwrap();
    assert_eq!(grant.path(), "/auth/v1/token?grant_type=refresh_token");
    assert_eq!(grant.expected.as_deref(), Some(ID));
    assert!(parse_reply(json.as_bytes(), Some("another-account"), 1).is_err());
    let mut linked = fixture();
    linked["user"]["app_metadata"]["provider"] = json!("email");
    assert!(parse_reply(linked.to_string().as_bytes(), Some(ID), 3).is_ok());
}
#[test]
fn only_confirmed_google_identity_from_a_complete_exchange() {
    for (path, bad) in [
        ("/user/is_anonymous", json!(true)),
        ("/user/email_confirmed_at", json!(null)),
        ("/user/id", json!("../local")),
        ("/refresh_token", json!("")),
        ("/token_type", json!("basic")),
        ("/expires_in", json!(0)),
        ("/user/app_metadata", json!({"provider":"email"})),
    ] {
        let mut v = fixture();
        *v.pointer_mut(path).unwrap() = bad;
        assert!(
            parse_reply(v.to_string().as_bytes(), None, 0).is_err(),
            "{path}"
        );
    }
}

#[test]
fn cancelling_browser_exchange_drops_a_stalled_request_without_retry() {
    use std::cell::Cell;
    let checks = Cell::new(0);
    let sends = Cell::new(0);
    let status = runtime().unwrap().block_on(cancel_on_change(
        || {
            checks.set(checks.get() + 1);
            checks.get() < 3
        },
        async {
            sends.set(sends.get() + 1);
            std::future::pending::<Result<(), Failure>>().await
        },
    ));
    assert_eq!(status, Err(Failure::Cancelled));
    assert_eq!(sends.get(), 1);
}
