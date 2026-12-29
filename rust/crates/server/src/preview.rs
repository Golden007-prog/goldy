//! Local catalog and optional public provider status. No account or microphone API.
use super::{SUPABASE, Service, json_result, local, reject};
use axum::{
    Json,
    extract::{Path, Query, State, rejection::JsonRejection},
    http::{StatusCode, Uri, header},
    response::Response,
};
use serde::Deserialize;
use serde_json::json;
use std::time::Duration;

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Search {
    #[serde(default, alias = "q")]
    query: String,
    group: Option<usize>,
    #[serde(default)]
    offset: usize,
    limit: Option<usize>,
}

pub(super) async fn catalog(uri: Uri) -> Response {
    if uri.query().is_some_and(|s| s.len() > 1024) {
        return reject(StatusCode::BAD_REQUEST);
    }
    let Ok(Query(search)) = Query::<Search>::try_from_uri(&uri) else {
        return reject(StatusCode::BAD_REQUEST);
    };
    // Use the same pagination, search and group bounds as the CLI and both native hosts.
    local(Json(json!({
        "op":"exercises", "query":search.query, "group":search.group,
        "offset":search.offset, "limit":search.limit
    })))
    .await
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub(super) struct Run {
    #[serde(default)]
    commands: Vec<String>,
}

pub(super) async fn exercise(
    Path(id): Path<String>,
    uri: Uri,
    body: Result<Json<Run>, JsonRejection>,
) -> Response {
    let Ok(index) = id.parse::<usize>() else {
        return reject(StatusCode::BAD_REQUEST);
    };
    if id != index.to_string() || uri.query().is_some() {
        return reject(StatusCode::BAD_REQUEST);
    }
    let Json(run) = match body {
        Ok(value) => value,
        Err(error) => return reject(error.status()),
    };
    local(Json(
        json!({"op":"exercise","id":index,"commands":run.commands}),
    ))
    .await
}

const PUBLISHABLE: &str = include_str!("../../../public/supabase-key.txt");
const MAX_SETTINGS: usize = 16 * 1024;

#[derive(Deserialize)]
struct Settings {
    external: Providers,
    disable_signup: bool,
}
#[derive(Deserialize)]
struct Providers {
    google: bool,
}

// Honor the host's HTTPS transport for this public read only. The authenticated
// goal relay uses a separate client. No caller input can select a proxy or CA.
pub(super) fn public_client() -> Option<reqwest::Client> {
    let mut client = reqwest::Client::builder()
        .https_only(true)
        .redirect(reqwest::redirect::Policy::none());
    if let Some(proxy) = ["HTTPS_PROXY", "https_proxy"]
        .iter()
        .find_map(|k| std::env::var(k).ok().filter(|s| !s.trim().is_empty()))
    {
        client = client.proxy(
            reqwest::Proxy::https(proxy)
                .ok()?
                .no_proxy(reqwest::NoProxy::from_env()),
        );
    }
    #[cfg(target_os = "linux")]
    if let Ok(bundle) = std::fs::read("/etc/ssl/certs/ca-certificates.crt") {
        for cert in reqwest::Certificate::from_pem_bundle(&bundle).ok()? {
            client = client.add_root_certificate(cert);
        }
    }
    client.build().ok()
}

fn public_check(client: &reqwest::Client) -> Option<reqwest::Request> {
    let key = PUBLISHABLE.trim();
    let suffix = key.strip_prefix("sb_publishable_")?;
    if !(1..=256).contains(&suffix.len())
        || !suffix
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_'))
    {
        return None;
    }
    client
        .get(format!("{SUPABASE}/auth/v1/settings"))
        .timeout(Duration::from_secs(5))
        .header("apikey", key)
        .header(header::ACCEPT, "application/json")
        .build()
        .ok()
}

async fn settings(mut response: reqwest::Response) -> Option<Settings> {
    if response.status() != StatusCode::OK
        || response
            .content_length()
            .is_some_and(|n| n > MAX_SETTINGS as u64)
    {
        return None;
    }
    let mut bytes = Vec::new();
    while let Some(chunk) = response.chunk().await.ok()? {
        if chunk.len() > MAX_SETTINGS - bytes.len() {
            return None;
        }
        bytes.extend_from_slice(&chunk);
    }
    serde_json::from_slice(&bytes).ok()
}

pub(super) async fn google_readiness(State(service): State<Service>, uri: Uri) -> Response {
    if uri.query().is_some() {
        return reject(StatusCode::BAD_REQUEST);
    }
    let unknown = |status| {
        json_result(
            status,
            json!({
                "live":false, "google":null, "signup":null, "ready":null
            }),
        )
    };
    if service.remote.is_none() {
        return unknown(StatusCode::OK);
    }
    let Some(client) = service.public_auth else {
        return unknown(StatusCode::SERVICE_UNAVAILABLE);
    };
    let Ok(_lease) = service.slots.try_acquire() else {
        return unknown(StatusCode::TOO_MANY_REQUESTS);
    };
    // Only the fixed public client key leaves this process. No caller headers,
    // body, callback, bearer, cookies or destination are copied. Redirects are disabled.
    let Some(request) = public_check(&client) else {
        return unknown(StatusCode::SERVICE_UNAVAILABLE);
    };
    let Ok(response) = client.execute(request).await else {
        return unknown(StatusCode::BAD_GATEWAY);
    };
    let Some(answer) = settings(response).await else {
        return unknown(StatusCode::BAD_GATEWAY);
    };
    let google = answer.external.google;
    let signup = !answer.disable_signup;
    json_result(
        StatusCode::OK,
        json!({
            "live":true,"google":google,"signup":signup,"ready":google && signup
        }),
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn readiness_request_is_fixed_and_has_no_user_credentials() {
        let req = public_check(&reqwest::Client::new()).unwrap();
        assert_eq!(
            req.url().as_str(),
            "https://rxtwlaxkkmbhjfrldchi.supabase.co/auth/v1/settings"
        );
        assert_eq!(req.method(), reqwest::Method::GET);
        assert_eq!(req.timeout(), Some(&Duration::from_secs(5)));
        assert!(req.body().is_none());
        assert!(req.headers().contains_key("apikey"));
        assert!(!req.headers().contains_key(header::AUTHORIZATION));
        assert!(!req.headers().contains_key(header::COOKIE));
    }

    #[tokio::test]
    async fn settings_require_success_and_explicit_bounded_public_booleans() {
        let mock = |status, body: Vec<u8>| {
            reqwest::Response::from(
                axum::http::Response::builder()
                    .status(status)
                    .body(body)
                    .unwrap(),
            )
        };
        let body = br#"{"external":{"google":true},"disable_signup":true,"unrelated":"ignored"}"#;
        let current = settings(mock(200, body.to_vec())).await.unwrap();
        assert!(current.external.google);
        assert!(current.disable_signup);
        assert!(settings(mock(307, body.to_vec())).await.is_none());
        assert!(settings(mock(200, b"{}".to_vec())).await.is_none());
        let mut full = body.to_vec();
        full.resize(MAX_SETTINGS + 1, b' ');
        assert!(settings(mock(200, full)).await.is_none());
    }
}
