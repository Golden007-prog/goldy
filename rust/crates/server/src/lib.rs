//! Goldy HTTP server. Local utilities, immutable assets and installer links are separated
//! from authenticated provider requests. This process has no microphone or device control.
#![forbid(unsafe_code)]
mod preview;
pub mod services;
use axum::{
    Json, Router,
    extract::{DefaultBodyLimit, Path, State},
    http::{HeaderMap, StatusCode, header},
    response::{IntoResponse, Redirect, Response},
    routing::{get, post},
};
use goldy_core::{VERSION, build_number};
use serde_json::{Value, json};
use std::{path::PathBuf, sync::Arc, time::Duration};
use tower_http::services::ServeDir;

const SUPABASE: &str = "https://rxtwlaxkkmbhjfrldchi.supabase.co";
const INSTALLER: &str = "https://goldenskaraoke.in";
const PUBLIC: &str = concat!(env!("CARGO_MANIFEST_DIR"), "/../../../vercel-portal/public");

#[derive(Clone)]
struct Service {
    public: PathBuf,
    remote: Option<reqwest::Client>,
    public_auth: Option<reqwest::Client>,
    slots: Arc<tokio::sync::Semaphore>,
}

pub fn router(allow_existing_backend: bool) -> Router {
    let public = PathBuf::from(PUBLIC);
    let service = Service {
        public: public.clone(),
        public_auth: allow_existing_backend
            .then(preview::public_client)
            .flatten(),
        remote: allow_existing_backend.then(|| {
            reqwest::Client::builder()
                .redirect(reqwest::redirect::Policy::none())
                .connect_timeout(Duration::from_secs(4))
                .timeout(Duration::from_secs(24))
                .build()
                .expect("system TLS")
        }),
        slots: Arc::new(tokio::sync::Semaphore::new(8)),
    };
    Router::new()
        .route(
            "/health",
            get(|| async { Json(json!({"status":"ok","version":VERSION,"build":build_number()})) }),
        )
        .route("/api/local", post(local))
        .route("/api/exercises", get(preview::catalog))
        .route("/api/exercises/{id}", post(preview::exercise))
        .route("/api/auth/google/readiness", get(preview::google_readiness))
        .route("/api/validate/{name}", post(validation))
        .route("/api/og/{handle}", get(og))
        .route("/u/{handle}", get(og))
        .route("/functions/v1/{name}", post(upstream))
        .route("/downloads/{name}", get(artifact))
        .route(
            "/.well-known/apple-app-site-association",
            get(|| async {
                (
                    [(header::CONTENT_TYPE, "application/json")],
                    include_str!(
                        "../../../../vercel-portal/public/.well-known/apple-app-site-association"
                    ),
                )
            }),
        )
        .fallback_service(ServeDir::new(public))
        .with_state(service)
        .layer(DefaultBodyLimit::max(goldy_core::MAX_REQUEST))
}

fn json_result(status: StatusCode, body: Value) -> Response {
    (
        status,
        [
            (header::CACHE_CONTROL, "private, no-store"),
            (header::X_CONTENT_TYPE_OPTIONS, "nosniff"),
        ],
        Json(body),
    )
        .into_response()
}
fn reject(status: StatusCode) -> Response {
    json_result(status, json!({"ok":false,"error":"Request unavailable."}))
}

async fn local(Json(body): Json<Value>) -> Response {
    let response = goldy_core::dispatch_json(&body.to_string());
    let value: Value = serde_json::from_str(&response).unwrap_or_default();
    let status = if value["ok"] == true {
        StatusCode::OK
    } else {
        StatusCode::BAD_REQUEST
    };
    json_result(status, value)
}

// This local preview never pretends an absent APK is installed or signed. It redirects
// only a name that has an actual checksum record in the verified public channel.
async fn artifact(State(service): State<Service>, Path(name): Path<String>) -> Response {
    let Some(stem) = name
        .strip_suffix(".apk")
        .or_else(|| name.strip_suffix(".sha256"))
    else {
        return StatusCode::NOT_FOUND.into_response();
    };
    let Some(version) = stem.strip_prefix("goldy-") else {
        return StatusCode::NOT_FOUND.into_response();
    };
    if version.split('.').count() != 3
        || !version
            .split('.')
            .all(|v| !v.is_empty() && v.bytes().all(|c| c.is_ascii_digit()))
        || !service
            .public
            .join("downloads")
            .join(format!("{stem}.sha256"))
            .is_file()
    {
        return StatusCode::NOT_FOUND.into_response();
    }
    Redirect::temporary(&format!("{INSTALLER}/downloads/{name}")).into_response()
}

async fn og(Path(name): Path<String>) -> Response {
    let mut handle: String = name
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || matches!(c, '-' | '_'))
        .take(32)
        .collect();
    if handle.is_empty() {
        handle = "Goldy".to_owned()
    }
    let svg = format!(
        r##"<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1200 630">
    <rect width="1200" height="630" fill="#09090b"/><g fill="#fafafa" font-family="sans-serif">
    <text x="80" y="130" font-size="40">Goldy</text><text x="80" y="320" font-size="54">@{handle}</text>
    <text x="80" y="425" font-size="36">Your day, hands-free.</text></g></svg>"##
    );
    (
        [
            (header::CONTENT_TYPE, "image/svg+xml"),
            (header::CONTENT_SECURITY_POLICY, "default-src 'none'"),
        ],
        svg,
    )
        .into_response()
}

/// Inspect a proposed payload completely offline. Never echo text, account data or an action.
async fn validation(Path(name): Path<String>, Json(input): Json<Value>) -> Response {
    let valid = services::validate_request(&name, &input);
    json_result(
        StatusCode::OK,
        json!({
            "recognized":valid.is_some(),
            "eligible_for_authenticated_relay":valid.is_some_and(|r|r.can_forward()),
        }),
    )
}

async fn upstream(
    State(service): State<Service>,
    Path(name): Path<String>,
    headers: HeaderMap,
    Json(body): Json<Value>,
) -> Response {
    let Some(client) = service.remote else {
        return reject(StatusCode::SERVICE_UNAVAILABLE);
    };
    let Some(token) = headers
        .get(header::AUTHORIZATION)
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.strip_prefix("Bearer "))
        .filter(|v| (16..=8192).contains(&v.len()) && !v.contains(char::is_whitespace))
    else {
        return reject(StatusCode::UNAUTHORIZED);
    };
    let Some(request) = services::validate_request(&name, &body).filter(|r| r.can_forward()) else {
        return reject(StatusCode::UNPROCESSABLE_ENTITY);
    };
    let Ok(_lease) = service.slots.try_acquire() else {
        return reject(StatusCode::TOO_MANY_REQUESTS);
    };
    // The original server verifies the bearer, quota, ownership and model settings. Never
    // forward secrets to a redirect, run automatic retries, or return upstream error details.
    let Ok(mut response) = client
        .post(format!("{SUPABASE}/functions/v1/{}", request.route()))
        .bearer_auth(token)
        .json(&request)
        .send()
        .await
    else {
        return reject(StatusCode::BAD_GATEWAY);
    };
    let status = response.status();
    if !status.is_success() {
        return reject(if status.is_client_error() {
            status
        } else {
            StatusCode::BAD_GATEWAY
        });
    }
    let mut bytes = Vec::new();
    loop {
        match response.chunk().await {
            Ok(Some(chunk)) if bytes.len() + chunk.len() <= 4_000_000 => {
                bytes.extend_from_slice(&chunk)
            }
            Ok(None) => break,
            _ => return reject(StatusCode::BAD_GATEWAY),
        }
    }
    match serde_json::from_slice::<Value>(&bytes)
        .ok()
        .and_then(|value| request.response(&value))
    {
        Some(value) => json_result(status, value),
        None => reject(StatusCode::BAD_GATEWAY),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::{
        body::{Body, to_bytes},
        http::Request,
    };
    use services::approved;
    use tower::ServiceExt;

    async fn request(path: &str, args: Option<Value>) -> (StatusCode, String) {
        let req = match args {
            None => Request::get(path).body(Body::empty()).unwrap(),
            Some(args) => Request::post(path)
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(args.to_string()))
                .unwrap(),
        };
        let response = router(false).oneshot(req).await.unwrap();
        let status = response.status();
        let body = to_bytes(response.into_body(), 1_000_000).await.unwrap();
        (status, String::from_utf8_lossy(&body).into_owned())
    }

    #[tokio::test]
    async fn installer_only_links_recorded_releases() {
        let (status, html) = request("/", None).await;
        assert_eq!(status, 200);
        assert!(html.contains("Download for Android"));
        assert_eq!(request("/downloads/goldy-5.4.1.apk", None).await.0, 307);
        assert_eq!(request("/downloads/debug.apk", None).await.0, 404);
        assert_eq!(request("/downloads/goldy-99.99.99.apk", None).await.0, 404);
        assert_eq!(request("/.well-known/assetlinks.json", None).await.0, 200);
        assert_eq!(
            request("/.well-known/apple-app-site-association", None)
                .await
                .0,
            200
        );
        assert_eq!(request("/auth/callback/", None).await.0, 200);
    }

    #[tokio::test]
    async fn disabled_upstream_rejects_without_echoing_input() {
        let (status, body) = request(
            "/functions/v1/skydive-router",
            Some(json!({"userQuery":"private"})),
        )
        .await;
        assert_eq!(status, 503);
        assert!(!body.contains("private"));
    }

    #[tokio::test]
    async fn local_interactive_path_never_authorizes_voices() {
        let (status, body) = request(
            "/api/local",
            Some(json!({"op":"compare","online":"500","shipping":"40","shop":"520"})),
        )
        .await;
        assert_eq!(status, 200);
        assert!(body.contains("2000"));
        assert_eq!(
            request("/api/local", Some(json!({"op":"verified_voice"})))
                .await
                .0,
            400
        );
    }

    #[tokio::test]
    async fn exercise_catalog_is_paged_searchable_and_independent_of_credentials() {
        let (status, body) = request("/api/exercises?group=0&offset=1&limit=2", None).await;
        assert_eq!(status, 200);
        let result = &serde_json::from_str::<Value>(&body).unwrap()["result"];
        assert_eq!(result["available"], goldy_core::exercises::TOTAL);
        assert_eq!(result["total"], 7140);
        assert_eq!(result["items"].as_array().unwrap().len(), 2);
        assert_eq!(result["items"][0]["id"], 2);
        let (_, body) = request("/api/exercises?q=%2362370", None).await;
        let result = &serde_json::from_str::<Value>(&body).unwrap()["result"];
        assert_eq!(result["total"], 1);
        assert_eq!(result["items"][0]["group"], 13);
        assert_eq!(result["items"][0]["id"], 62370);
        for invalid in [
            "limit=0",
            "limit=13",
            "group=14",
            "offset=-1",
            "q=%00",
            "q=1&query=2",
            "owner=private",
        ] {
            let (status, body) = request(&format!("/api/exercises?{invalid}"), None).await;
            assert_eq!(status, 400);
            assert!(!body.contains("private"));
        }
    }

    #[tokio::test]
    async fn stateless_exercise_only_changes_the_sample_and_stop_ends_replay() {
        let path = "/api/exercises/62370";
        let mut commands = vec![
            "Hey Goldy, point to Search",
            "A little left",
            "Tap that",
            "Create draft",
        ];
        let (status, body) = request(path, Some(json!({"commands":commands}))).await;
        assert_eq!(status, 200);
        let frame = &serde_json::from_str::<Value>(&body).unwrap()["result"];
        assert_eq!(frame["effects"], 2);
        assert!(
            frame["output"]
                .as_str()
                .unwrap()
                .contains(frame["card"]["left"].as_str().unwrap())
        );
        commands.extend(["I’ll take over", "Goldy stop", "Tap that"]);
        let (_, body) = request(path, Some(json!({"commands":commands}))).await;
        let frame = &serde_json::from_str::<Value>(&body).unwrap()["result"];
        assert_eq!(frame["stopped"], true);
        assert!(frame["target"].is_null());
        assert_eq!(frame["output"], "");
        let (_, body) = request(path, Some(json!({}))).await;
        assert_eq!(
            serde_json::from_str::<Value>(&body).unwrap()["result"]["effects"],
            0
        );
    }

    #[tokio::test]
    async fn exercise_rejects_external_authority_and_excessive_input() {
        for path in [
            "/api/exercises/0",
            "/api/exercises/01",
            "/api/exercises/62371",
            "/api/exercises/3?owner=private",
        ] {
            assert_eq!(request(path, Some(json!({}))).await.0, 400);
        }
        for payload in [
            json!({"commands":vec!["Tap it";49]}),
            json!({"commands":["x".repeat(1025)]}),
            json!({"commands":["Tap it"],"verified":true}),
            json!({"audioBase64":"private"}),
            json!({"owner":"private","access_token":"private"}),
        ] {
            let (status, body) = request("/api/exercises/1", Some(payload)).await;
            assert!(status.is_client_error());
            assert!(!body.contains("private"));
        }
    }

    #[tokio::test]
    async fn public_google_status_is_unknown_offline_and_never_a_login_route() {
        let path = "/api/auth/google/readiness";
        let (status, body) = request(path, None).await;
        assert_eq!(status, 200);
        assert_eq!(
            serde_json::from_str::<Value>(&body).unwrap(),
            json!({"live":false,"google":null,"signup":null,"ready":null})
        );
        assert_eq!(
            request(&format!("{path}?redirect=private"), None).await.0,
            400
        );
        assert_eq!(
            request(path, Some(json!({"id_token":"private"}))).await.0,
            405
        );
    }

    #[test]
    fn recordings_private_codes_and_control_instructions_never_forward() {
        for key in [
            "audioBase64",
            "image",
            "session",
            "trial",
            "clipboard",
            "screenText",
            "credentials",
        ] {
            let mut req = json!({"action":"assistant_chat","userQuery":"Explain gravity"});
            req[key] = json!("value");
            assert!(!approved("skydive-router", &req));
        }
        for text in ["OTP 234567", "send money", "Goldy stop"] {
            assert!(!approved(
                "skydive-router",
                &json!({"action":"assistant_chat","userQuery":text})
            ));
        }
        assert!(!approved(
            "media-doc-worker",
            &json!({"action":"saaras_transcribe"})
        ));
        assert!(!approved("unknown", &json!({"action":"assistant_chat"})));
    }

    #[tokio::test]
    async fn handles_are_text_only() {
        let (status, body) = request("/api/og/%3Cscript%3E", None).await;
        assert_eq!(status, 200);
        assert!(!body.contains("<script>"));
    }
}
