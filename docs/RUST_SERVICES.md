# Rust service contracts

The Rust service layer lives in [services.rs](../rust/crates/server/src/services.rs) and its [submodules](../rust/crates/server/src/services). It checks inputs and parses results without a provider client, credentials, network requests or device permissions. Run the server with its default offline settings to inspect local contracts.

## Try the exercise catalog

Start the local service with `cargo run --offline --locked -p goldy-server`. It listens on `127.0.0.1:3091` by default. These two endpoints always work offline, even when the optional remote mode is selected.

```bash
curl -fsS 'http://127.0.0.1:3091/api/exercises?group=0&offset=0&limit=2'
curl -fsS 'http://127.0.0.1:3091/api/exercises?q=%2362370'
curl -fsS 'http://127.0.0.1:3091/api/exercises/62370' \
  -H 'Content-Type: application/json' \
  -d '{"commands":["Hey Goldy, point to Search","A little left","Tap that","Create draft"]}'
```

- `GET /api/exercises` returns `ok` and a `result` with the 14 group names, the full count in `available`, the filtered count in `total` and a page of `items`. Optional parameters are `query` or `q` (up to 80 characters, use a URL-encoded # for exact ID lookup), zero-based `group` and `offset`, and `limit` (1–12, default 8). There are 62,370 distinct pairs of catalog entries. Each is a local exercise using the same set of actions.
- `POST /api/exercises/{id}` accepts a canonical decimal ID from 1 through 62370. Send `{}` to see its initial cards, or an object containing only `commands` (at most 48 strings of 1,024 bytes each). Each request starts from scratch and returns a single resulting practice frame. The example creates a local draft with both cards. Append “I’ll take over” to pause. “Goldy stop” clears the draft and ends that replay. No device action, account session, persistent update, microphone or network is involved.

## Google availability

`GET /api/auth/google/readiness` reports `{"live":false,"google":null,"signup":null,"ready":null}` offline. It accepts no query parameters. To check public provider settings, explicitly run `cargo run --locked --offline -p goldy-server -- --existing-backend`. This option also enables the authenticated relay described below. The readiness check performs a single read against the configured project's fixed Supabase Auth settings URL. It sends only the bundled publishable key, follows no redirects and never forwards a caller's headers. This public check uses a separate HTTPS-only client that honors the host’s HTTPS proxy settings and Linux system CA bundle. The authenticated relay’s transport is unchanged. The request timeout is five seconds and responses are bounded at 16 KiB.

Only a valid live response sets `live` true. `ready` is true when both Google and new account registration are enabled. A failed check returns a non-success status and unknown availability. This endpoint cannot sign anyone in or establish that the consent app is published, redirect URLs are approved or the Android certificate is registered.

## HTTP entry points

`POST /api/validate/{name}` returns two booleans, `recognized` and `eligible_for_authenticated_relay`. It does not echo the submitted text. Recognition means the payload passed the local contract. It does not establish identity, consent, quota or permission to perform any action.

`POST /functions/v1/{name}` uses the existing Supabase project only when the server's upstream mode is enabled. The relay checks the bearer format, rejects unsupported fields, derives the path from the typed request, and validates the response against that same request. Supabase verifies the signed-in, non-anonymous user and applies the original quota rules. Invalid or incomplete replies fail closed. No provider key is needed in the Rust server.

| Original function | Rust processing | Relay eligibility |
| --- | --- | --- |
| `goal-starter` | Seven goal categories, local days and targets, structured model output, bounded seven-day drafts and a separate risk decision | Authenticated, non-anonymous Supabase account required |
| `goal-practice` | All ten exercise formats, catalog lookup, answer and option validation, ordered sequence checks, dialogue branches and privacy cards | Same account check |
| `goal-companion` | Draft or talk only, paired reply context, document format by routine, structured documents, managed session output and optional speech | Same account check |
| `skydive-router` | Offline `assistant_chat` contract, supported speakers, language choice, route and risk validation, consistent spoken and displayed replies | Held offline |
| `media-doc-worker` | Offline `karaoke_prepare` and `cowork_execute` text contracts. Dictation and transcription use separate metadata helpers | Held offline |
| `book-page-reader` | Reviewed JPEG envelope and size limits, job-bound polling and one-page ordered text extraction | Mobile transport only |
| `voice-practice` | Consent and upgrade checks, routine bounds, one outstanding turn, eight-turn and 60-second limits, safe transcript and audio metadata ordering | Mobile transport only |
| `voice-cron-dispatcher` | Quiet hours in India, from 22:00 until 06:00 | Server scheduler only |

The checked-in router can fall back to a demo account. The media worker also uses a fixed identity for several actions. These contracts can be tested offline. Before enabling either through the relay, require a verified non-anonymous account and that account's own quota reservation in the deployed handler. Never use a client-supplied owner or service key to establish authority.

## Provider and privacy boundaries

- `validate_request` returns a typed request. Call `can_forward` before network work. `Request::response` projects only supported result fields. A recognized prompt or model response cannot dispatch an Android action.
- The provider helpers accept structured results for deterministic offline tests. They do not create an agent, reserve quota, generate audio, open sockets, upload files, call a model or modify a user's tracker. The existing Edge functions continue to handle those operations.
- Translation uses Mayura for its eleven supported languages and `sarvam-translate:v1` with a named source outside that set. Odia uses `od-IN` in the language catalog and `or-IN` on the Dictate endpoint. The Dictate style and context fields contain JSON strings. Automatic transcription uses `unknown`, with `saaras:v4` and `codemix`.
- Caller-provided audio, images, credentials, raw screen trees, prior assistant histories, tool calls and arbitrary provider URLs cannot enter the text relay. The private voice coach has no network route here.
- The page helpers check a container and parsed metadata. A trusted mobile client must still re-encode and review the page. The practice state machine tracks event order and byte counts. It never creates an authenticated session or grants microphone access.

## Offline verification

Run the following from the repository root with the locked dependencies present.

```bash
cargo test --locked --offline -p goldy-server
cargo clippy --locked --offline -p goldy-server --all-targets --no-deps -- -D warnings
```

The tests compare all 420 routine IDs and the 70 document identifiers with the Edge sources. They exercise the 4,200 routine and exercise combinations and 4,200 routine and document combinations as catalog checks, alongside negative request, response, privacy, scheduling and cancellation cases. No live account or deployed function is used. A successful local check does not establish production availability or authorize publication.
