# AGENTS.md — Goldy v5.6.0 candidate · Monochrome Motion AI Companion (`Golden007-prog/goldy`)

Shared source-of-truth for Google Antigravity IDE and OpenAI Codex CLI.

## Goldy 5.6.0 build 18

Read [the review guide](docs/GOLDY_5_6.md) before packaging. The connected Rust APK and the full Android review APK handle browser sign-in. The offline Rust APK has no Internet permission. None can be promoted. Keep sign-in one-use, owner-scoped and restricted to the existing Supabase origin. Never send voice checks to an account or assistant endpoint. Run both mobile workflows and inspect actual reports. Count the 62,370 sample scenarios by unordered pair, separately from supported device actions.

## Rust migration

The root Cargo workspace builds ten crates under `rust/crates`. Start with [Rust setup](docs/RUST.md). Run `cargo fmt --all -- --check`, `cargo clippy --locked --workspace --all-targets -- -D warnings` and `cargo test --workspace --locked`. Use the [Cloud commands](docs/GOLDY_CLOUD.md) for Android including the NDK and real APK checks. Run `tools/check_rust_bindings.py` after building the host library and WebAssembly. Do not accept arbitrary JSON as proof of a verified utterance, a payment, a permission or an app effect.

Retain the KMP/native hosts for platform integration and equivalence checks while porting. A Rust NativeActivity debug preview is a separate package. Never stage that APK as Goldy. Keep the verified original signing identity and current public channel until the protected release gates pass. The Rust service defaults to offline loopback. No public provider calls are required for tests.

## Architecture (Native Kotlin Multiplatform Mobile Application)
- **Shared Core & Compose Multiplatform UI (`shared/`)**: 85%+ of app code (`commonMain`, `androidMain`, `iosMain`) compiled natively for Android JVM 17 bytecode and iOS ARM64 static `SankalpShared.framework`.
  - **Dual High-Contrast Monochrome Minimalist Motion System (`ui/GoldyGlassTheme.kt`, `ui/GoldyMotionComponents.kt`)**:
    - `LocalGoldyPalette` / `GoldyMonochromePalette` persisted via `ui_monochrome_light`:
      - **Black Mode ("Obsidian & Chalk")**: `#050505` bg, `#0F0F11` surface, `#18181B` subtle, `#27272A` 1dp border, `#FAFAFA` text (`>19:1`), `#A1A1AA` muted (`>7:1`), `#FFFFFF` ink / `#050505` onInk.
      - **White Mode ("Gallery Paper & Jet Ink")**: `#FAFAFA` bg, `#FFFFFF` surface, `#F1F1F4` subtle, `#E4E4E7` 1dp border, `#09090B` text (`>19:1`), `#52525B` muted (`>7:1`), `#09090B` ink / `#FFFFFF` onInk.
      - Semantic colors strictly for status meaning only: `live` (Emerald), `danger` (Red), `caution` (Amber).
    - **Kinetic Motion Components**: 60-tick counter-rotating Vernier dial `GoldyLivingOrbHero` + 3 harmonic monochrome waves, spring-morphing invert pill dock + sonar-pulse Mic FAB (`GoldyFloatingPillDock`), precision notched dock (`GoldyNotchedActionDock`), interactive 4-4-4-4 `MonochromeBreathingHalo`, monochrome waveform pill, 4-dot geometric spinner, specular edge shimmer bar.
  - **Consumer v5.0.0 Brain, Languages & Voices**:
    - `brain/Omni500kFeatureEngine.kt` indexes **524,288 distinct parameterized inputs** for 32 offline tools in `OfflinePlans.kt` (16 rates per tool × 1,024 quantities). Shortcut aliases, settings, contact actions and out-of-range custom estimates are excluded from this count. See `OfflinePlanExecutionTest` for the exhaustive inverse and local execution checks.
    - `brain/BasicActions90kEngine.kt`: `WakeWordMatcher` phonetic Roman + Indic script wake matching + `240+` known apps + `InstantMathOrConvert` + `InAppControl` (`theme:light/dark/toggle`, tabs, `sheet:lang`) + ringer modes + storage/RAM/clipboard + QR/Lens + safe SOS `112` dialer prep + `92,160` instant basic phone actions.
    - `brain/Touchless40kRegistry.kt` (`41,577` scenarios in `docs/GOLDY_40000_TOUCHLESS_SCENARIOS.md`), `brain/BixbySkydiveBrain.kt` (`108` subagents, `10,799` ideas).
    - `model/LanguageAndVoiceCatalog.kt`: **`232` particular languages, regional dialects & global accents** + **`260` selectable voices** (`My Cloned Voice` + `222` `bulbul:v4-flash` personas + `37` `bulbul:v3` studio voices) + native 12s reading scripts & preview sentences for all 12 clone languages.
  - **Consumer screens** use `GoldenSankalpApp.kt`, the onboarding and profile flows, Voice studio, five Life sections, Family and Post. `LifeCommands.kt` owns account-scoped persistence and the eight progress values. The emergency card and 12-language phrasebook are in `OfflineAccessSheet.kt`.
  - **Platform bridges** call `LocalCommands.handleChecked` before platform-specific actions. Validate every step before a macro mutates state. Preserve unsupported-action guidance on iOS. Android uses a single background recorder with a 420 ms echo guard and an explicit handoff to the manual microphone.
- **Native Android App (`androidApp/`)** uses package `in.goldenskaraoke.sankalp`, label **Goldy**, candidate build **17** and version **5.5.0** from `release.xcconfig`.
  - `MainActivity.kt` syncs Android status/nav bar icon luminance via `WindowCompat.getInsetsController` + `OnSharedPreferenceChangeListener` (unregistered in `onDestroy`).
  - `PhoneVoiceController.kt` handles `InstantMathOrConvert`, `InAppControl` (`__NAV__:`), ringer modes, `StatFs` storage, `ActivityManager` RAM, OTP-redacted clipboard, QR/Lens, safe `ACTION_DIAL` for emergency shortcodes (`112`/`100`/`108`/`911`).
  - `SystemCamera.kt` opens the phone camera. `UniversalCameraHudController.kt` may process one live preview per question from the opted-in, unlocked, focused Samsung Camera window on Android 14+. The alternative `TouchlessCameraVisionActivity.kt` uses CameraX Preview and ImageAnalysis. Keep the shutter untouched. Never save preview frames, read the full display or bypass protected windows.
  - `SkydiveOverlayService.kt` uses only `specialUse | microphone`. Optional paired patterns and the short voice check may acknowledge a wake or pause listening. They cannot authorize transcription or actions. In Wake first, keep audio local while waiting. Keep call, playback, dictation, stop and account checks before all commands.
  - `WakeSpeaker` evaluates paired wake and stop samples only. Preserve earlier `wake1` and `wake2` comparisons. Newly enrolled `wake3` pairs require both contour and full-band checks. The command path requires the normal owner gate even after a chime. `ConcurrentSpeech` is an additional local veto, enabled by default. `VoiceTrial` must have no network, command dispatch or enrollment capability.
- **Native iOS App (`iosApp/`)** uses bundle `in.goldenskaraoke.sankalp.ios`, display name **Goldy**, candidate version **5.5.0** and build **17**.
- **Supabase** project `rxtwlaxkkmbhjfrldchi` in `eu-central-1`. Migration 008 defines the original phrase catalog. A read-only check on 26 December 2026 found 512 rows and a total of 524,288 phrase variants. The on-device planner index has separate semantics. Do not add these totals together.
- **Vercel Portal (`vercel-portal/`)**: Deployed to `https://goldenskaraoke.in` (installer card, App Links, Universal Links, OAuth bounce, `/api/og`).

## Hard Guardrails
1. **ZERO SECRETS IN REPO**: Never commit `.env*`, `.jks`, `.keystore`, `keystore.properties`, or `SARVAM_MASTER_API_KEY`.
2. **ZERO DEVELOPER JARGON IN CONSUMER UI**: Keep Sarvam model names, raw speaker IDs, `Prism noul`, and telemetry strictly out of the everyday user UI.
3. **Sarvam Guardrails**: Prism `/v2/systemone` text-only (`state <= 14000` chars); Sarvam 105B `max_tokens >= 1024`; `saaras:v4`, `bulbul:v4-flash` (`bulbul:v3` fallback), `/v2/dictate` `or-IN` for Odia, `sarvam-translate:v1` outside Mayura's 11 langs.
4. **Android 14/15 Safety**: `SkydiveOverlayService` uses `microphone|specialUse` only.
5. **Hard Financial & OTP Firewall**: Always enforce `PAYMENT_GUARD_STOP`, refuse `isPassword`/OTP/PIN/CVV auto-typing, redact 4–8 digit banking OTPs, and never place unconfirmed `ACTION_CALL` to emergency shortcodes (`ACTION_DIAL` only).

## Linux and CI verification

Start with [Cloud setup](docs/GOLDY_CLOUD.md) and the [current checkpoint](docs/CODEX_CLOUD_PROGRESS.md). Run `bash tools/cloud-setup.sh` followed by `bash tools/cloud-verify.sh`. The setup script verifies Gradle 8.12 and Deno 2.9.10 and uses the frozen lock. Read fresh XML and console results for each run. Historical audit records are separate from the current review.

- The Android Cursor is off by default. Use the [capability table](docs/GOLDY_ANDROID_CURSOR.md) and run the debug-only [independent fixture](docs/GOLDY_CURSOR_FIXTURE.md) checks. Never use a grid cell, unverified label, model response or remote coordinate to authorize an effect.
- Keep the [private voice check](docs/GOLDY_COACH.md) separate from online practice. A test cannot upload, trigger an action or create a profile. Preserve [capture and cancellation boundaries](docs/GOLDY_VOICE_BOUNDARIES.md).
- Release builds must fail closed without the existing signing identity. `:androidApp:assemblePreview` is unsigned. Use the [protected release procedure](docs/GOLDY_RELEASE.md) and verify every historical download before staging.
- Change `release.xcconfig` for future Android and iOS version bumps. Update release records only from the specific reviewed build.

## Exact Windows Verification Commands (Use Cached Gradle 8.12!)
- Do **NOT** use `./gradlew` when `services.gradle.org` times out on `8.10.2-bin.zip`; use cached Gradle 8.12 directly:
  - `C:\Users\oikan\.gradle\wrapper\dists\gradle-8.12-all\ejduaidbjup3bmmkhw3rie4zb\gradle-8.12\bin\gradle.bat :shared:testDebugUnitTest :androidApp:assembleRelease --no-daemon`
- **Windows Screenshot Rule**: Never redirect `adb exec-out screencap -p > file.png` in PowerShell 5.1 (corrupts PNGs as UTF-16LE). Always use:
  - `adb -s RZ8T50YNPMF shell screencap -p /sdcard/goldy_shot.png`
  - `adb -s RZ8T50YNPMF pull /sdcard/goldy_shot.png <local-path.png>`
- Connected device: Samsung Galaxy A23 (`RZ8T50YNPMF`, Android 14 / SDK 34).
- **Verification record** is in `docs/CODEX_MORNING_ITERATION_LOG.md`. Run `python -B tools/verify_goldy_audits.py` to check the audit export. Use the completed run counts below.

## 5.4.1 verification

Build 16 passed 882 shared, 62 Android and 176 offline edge tests. The [speaker evaluation](docs/GOLDY_5_4_1_RELEASE.md) separates synthetic device command trials from paired wake trials. Keep new templates compatible with the `wake3` contour and full-band checks and older saved formats. A borderline local phrase may be measured at one additional 10 ms offset. Never reuse this retry for command verification. The A23 command run accepted 33/48 matching clips, 0/720 other speakers, 0/240 speaker switches and 2/16 quieter overlaps. These figures are synthetic. Do not present them as real-world owner accuracy.

## 5.4.0 verification

Android build 15 passed 869 shared, 45 Android and 176 offline edge tests. The A23 review covered 27 screenshots including 17 on the published APK. The existing archive revalidated 1,056 reviews, 6 failed attempts and 0 timeouts. The public APK matched the A23 installation. Live owner voice and background overlap remain follow-up checks.

See [build 15 evidence](docs/GOLDY_5_4_RELEASE.md). `ActivityWeek` and `GoalCompanionApi` each cover 420 activities in ten formats. Weekly plans run locally. The deployed `goal-companion` v4 includes `documents.ts` and the shared routine catalog, with its own authentication and quota checks. The study library has 20,561 compatible previews. These are parameter combinations. Keep notification readouts limited to approved app names, labels and counts. Never commit test audio or install the instrumentation package as a public release.

## 5.3.0 verification

Build 14 passed 820 shared, 31 Android and 172 offline edge tests. Follow [the release record](docs/GOLDY_5_3_RELEASE.md) for the scope of the device and model checks. The production router and media worker are version 11. Goal starter, practice and companion are version 3, with voice practice version 2. Keep the server-owned 420-routine list aligned with the Kotlin catalog. Count selectable combinations separately from unique operations.

The on-device speaker gate uses the two 192-dimensional profiles produced at enrollment. Never send speech or authorize a command from wake matching alone. Notification filtering requires explicit app choices. Preserve the work-profile, sensitive-data and lock guards. Snapchat only responds to unambiguous camera and preview controls. Never automate sending, sharing, publishing or payment steps.

## 5.2.1 verification

Android build 12 passed 690 shared, 8 Android and 101 offline edge tests. The live router is version 9. Both mobile command entry points consult `ClockQuestions.answer` for time and date before assistant requests. Keep questions about using a control separate from commands to operate it. The short-lived conversation context must never retain screen reads, private codes or payment requests. See [5.2.1 verification](docs/GOLDY_5_2_1_RELEASE.md).

## 5.2.0 verification

Android build 11 passed 673 shared tests, 8 Android tests and 86 offline edge-function tests. Include `:androidApp:testDebugUnitTest` alongside the cached Gradle command above. `GoalCoach.kt` pairs 210 activities with 20 tools for 4,200 validated routes and distinct guide requests. Keep aliases separate from feature counts. The live router and media worker are version 8. Preserve unrelated deployed changes when updating either. See [release evidence and remaining checks](docs/GOLDY_5_2_RELEASE.md).

## 5.1.1 verification

Android build 10 passed 617 shared tests and 50 edge-function tests. Home, Goals and Voice are the main sections. Seven goals provide 210 activities with 423,360 weekday/time combinations. Voice matching is required for Android hands-free mode and online cloning is optional. The A23 supports call alerts and explicit pickup. No live SIM or WhatsApp audio route was verified. See [release evidence](docs/GOLDY_5_1_RELEASE.md).

## 5.0.0 verification

Android 5.0.0 build 8 passed 502/502 shared tests and 10,000 fuzz cases. The sign-in router passed 18/18 offline tests. All 524,288 calculator presets ran through the shared router. The audit export contains 1,056 validated reviews, 6 failed attempts and 0 timeouts. The 64 focused Gradle checks and four A23 screen reviews produced 176 inspected PNGs. Retained logs had 0 AndroidRuntime errors. Google sign-in reached onboarding on the A23 and a successful Google login was recorded by Supabase. Follow-up checks include camera previews in better lighting, frame times and iOS hardware.

Google Cloud uses the public web audience for native Google sign-in. The client secret stays in the Supabase provider settings. Keep nonce checks enabled. Goldy’s signed release must match its Android OAuth client. The live `skydive-router` v7 was patched from the deployed v6 source, preserving its unrelated behavior. Review source drift before any future full router deployment.
