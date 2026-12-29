# Goldy 5.6.0 · Android build 18

Review this on the Rust branch. The current public installer remains on the signed 5.4.1 release. The release and review packages have different application IDs. Never publish a review or debug build to the existing download channel.

## Choose a build

| Android task | Package | Use |
| --- | --- | --- |
| `:rustApp:assembleConnected` | `in.goldenskaraoke.goldy.rust.connected` | Goldy Rust. Native Rust screen, Google sign-in in the browser, offline mode, local progress, voice coach and cursor exercises. Android 8+, ARM64 or x86-64. |
| `:rustApp:assembleDebug` | `in.goldenskaraoke.goldy.rust` | Offline preview. No Internet permission. |
| `:androidApp:assembleReview` | `in.goldenskaraoke.sankalp.review` | Full mobile integration, including the Android voice and accessibility services and the browser sign-in path. This test package uses a debug signer. |
| `:androidApp:assemblePreview` | `in.goldenskaraoke.sankalp` | Unsigned input for the protected production job. Never install or distribute it. |

The connected client only requests Internet and microphone permissions. Voice setup is optional. The native credential manager uses the registered production Android identity in the full app. The two account-enabled development apps use the system browser, avoiding a dependency on a production signing certificate. Android may ask which installation should receive a Google return link. Choose the one that started the attempt. If an older installation already owns the verified App Link, it may receive the callback. Use an isolated Android profile for review. The verifier belongs to the initiating installation, so a misdirected link cannot sign in elsewhere.

The new Rust client is a separate app. It does not operate other apps, listen in the background, invoke cloud speech providers or automatically migrate an existing signed installation. The full app still uses native Android, Swift and Kotlin/Compose hosts. Hosted identity, quotas, SQL and provider integrations remain on Supabase. The new Rust service is a separate, loopback-only host for local features and a limited authenticated relay. It has no production signing or deployment capability.

## Google sign-in

In Goldy Rust choose **Continue with Google** or **Use offline**. For a signed-in account, sign out through Settings. Use **Save on this device** to persist progress. Local offline and each signed-in account have separate private directories. A server-approved session is required to reopen an account's progress. On sign-out the client drops the current recorder, selections, temporary voice match and pending work. No login is required to explore sample tasks in the Rust client.

The Rust `goldy-account` crate generates a fresh PKCE verifier on the phone, sends the S256 challenge through the system browser and exchanges a short-lived code only at the pinned Supabase origin. Android Keystore protects pending verifiers and rotating refresh tokens. The small Java NativeActivity subclass only forwards replacement intents to the host. The existing mobile apps also check one-use browser callbacks, handle cold starts, isolate account languages and enforce session expiry. The iOS host uses device-only Keychain storage.

See [Google release checks](../supabase/GOOGLE_LOGIN.md). Public provider readiness or a Google redirect is insufficient evidence of successful consent. Verify a new ordinary Google user, a returning account, a denied account, cancellation, callback after restart, expiry and sign-out on an authorized test installation. Do not ask a user to share Google credentials, a sign-in link, an authorization code or a stored token.

On Home, enter **Explore tasks** or **Try task 1** to open a local exercise. If Goldy Rust cannot answer an ordinary typed question locally, a signed-in user can choose **Ask online**. Goldy confirms the account with Supabase and sends only the question and language to the existing assistant service. It excludes recordings, screen content, profiles and history. The answer can only be displayed as text. Stop or leave Home to discard a late reply. An already submitted request cannot be recalled.

## Explore 62,370 practice tasks

On the Rust client open **Voice → Start practice → Explore tasks**. In the full app use **Voice → Cursor → Start practice → Explore tasks**. Search by topic, routine, activity format or number, including `#1` and `#62370`.

| Example command | Result |
| --- | --- |
| Hey Goldy, point to Search | Number two local cards. |
| A little left | Point at the first card. A repeated move past the edge clears the target. |
| Tap that | Open the selected sample once. |
| Create draft | Build an unsent study or routine draft using the selected card first. |
| Undo | Discard the draft. |
| I’ll take over | Pause and drop the current selection. |
| Goldy stop | End the exercise. In the integrated app this also pauses listening. |

Every task combines two different items within the same subject or goal. Each unordered pair has one permanent catalog number for this version. Reversed choices, alternate wording, translated commands, retries and pauses are excluded from the count.

| Collection | Calculation | Tasks |
| --- | --- | ---: |
| Study | Seven subjects × 120 × 119 ÷ 2 | 49,980 |
| Routines | Seven goals × 60 × 59 ÷ 2 | 12,390 |

The engine uses 14 activity formats. Each pair produces a distinct local draft. The total measures practice scenarios. It gives no permission to tap, send, post, purchase, or use a real account on another app. The exhaustive Rust test executes both choices for every pair and checks both the selection order and the resulting draft.

## Reproduce

```bash
bash tools/cloud-setup.sh
bash tools/cloud-verify.sh
cargo run --locked -p goldy-cli -- tasks "science"
cargo run --locked -p goldy-cli -- task 1
cargo run --locked -p goldy-cli -- export-tasks > Goldy-tasks.csv
python3 -B tools/export_exercises.py
node tools/check_exercises.mjs
python3 -B tools/check_login_apks.py
python3 -B tools/export_goldy_rust.py Goldy-Rust.zip
```

Use a separate Cargo target directory for each checkout. The offline HTML embeds the Wasm module and makes no network requests. The browser exercise host is separate from the native mobile UI. The CSV includes an example draft per task. The [service guide](RUST_SERVICES.md) documents the Rust APIs.

Use [the release procedures](GOLDY_RELEASE.md) for any promotion. The [shared-room and Stop findings](RUST_VOICE_RECHECK.md) still require independent verification. The Apple association requires a real team prefix. Do not publish without the protected signing identity, verified installer history, review and environment approval.


## iOS host and performance

The shared practice browser calls the Rust library on iOS. **Voice → My voice → Private microphone check** opens a foreground SwiftUI recorder. On an explicit tap it keeps at most four seconds in memory, converts the sample to 16 kHz mono and gives the sample to the Rust quality checker for wiping and feedback. It cannot enroll, authorize a command or verify who spoke. Device-only services such as Android accessibility actions have no equivalent permission on iOS.

For local C ABI timing, run `cargo build --locked -p goldy-ffi --profile mobile --lib` followed by `python3 -B tools/measure_rust_routes.py`. The clock measures native dispatch including JSON decoding and response serialization. No device rendering, network or microphone delay is included.
