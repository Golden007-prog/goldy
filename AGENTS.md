# AGENTS.md — GoldenSankalp 8x (`Golden007-prog/goldy`)

Shared source-of-truth for Google Antigravity IDE and OpenAI Codex CLI.

## Architecture (Native Kotlin Multiplatform Mobile Application)
- **Shared Core & Compose Multiplatform UI (`shared/`)**: 85%+ of app code (`commonMain`, `androidMain`, `iosMain`) compiled natively for Android JVM 17 bytecode and iOS ARM64 static `SankalpShared.framework`. Contains all 8 equal tracks, 22 scheduled Indian languages + `en-IN`, 440-feature catalog (`F-001`–`F-440`), 64-bit `FrameDeltaGate` pHash engine, Chapter 26 `PhoneticWordResolver`, Ktor + Supabase Realtime WebSocket repository, and complete Compose Multiplatform UI.
- **Native Android App (`androidApp/`)**: Package `in.goldenskaraoke.sankalp`. Dual-Window Split Overlay (`SkydiveOverlayService` with `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE` click-through vector ink canvas + draggable Floating Pill), `SankalpAccessibilityService` (<4ms UI tree + `prismNoulProb >= 0.90` guarded tap gate), `UniversalCameraHudController` (8-mode top-bezel camera AR bar clearing bottom 164dp shutter), native Credential Manager + `goldensankalp://auth/callback` Google Sign-In, 16kHz PCM WAV mic, `MediaPlayer` Bulbul TTS, signed V2/V3 release APK.
- **Native iOS App (`iosApp/`)**: Bundle `in.goldenskaraoke.sankalp.ios`. XcodeGen (`project.yml`) SwiftUI host wrapping `SankalpShared.MainViewController()`, `BroadcastExtension` (`SampleHandler.swift` ReplayKit 1.25fps `0.25x` downsampler inside `autoreleasepool` <15MB RAM), and `LiveActivityExtension` (`SankalpLiveActivity.swift` Dynamic Island & Lock Screen ActivityKit HUD). Built automatically on `macos-15` GitHub Actions runner into `.ipa`.
- **All-In Supabase Backend (`supabase/`)**: Project `rxtwlaxkkmbhjfrldchi` (`eu-central-1`). 13 RLS-protected tables + `UNLOGGED` `edge_prompt_cache`, `supabase_vault` BYOK + encrypted system master key, Storage (`private-docs`, `public-reels`), Realtime, IST `pg_cron`, and 3 active Deno Edge Functions (`skydive-router`, `media-doc-worker`, `voice-cron-dispatcher`).
- **GCP Google Sign-In Only**: Project `goldy-518810` (`oikantik39@gmail.com`) strictly for OAuth 2.0 Client IDs (`openid email profile` + optional `drive.file`).
- **Installer & Deep-Link Portal (`vercel-portal/`)**: Deployed to `https://goldenskaraoke.in` strictly for mobile APK/IPA download + QR, `assetlinks.json`, `apple-app-site-association`, `goldensankalp://auth/callback` OAuth bounce, and `/api/og` share cards (not a webapp).

## Hard Guardrails
1. **ZERO SECRETS IN REPO**: Never commit `.env*`, `.jks`, `.keystore`, `keystore.properties`, or `SARVAM_MASTER_API_KEY`.
2. **Sarvam Prism (`/v2/systemone`)**: Text-only, never send `images`, `temperature`, `max_tokens`, or `stream`. Keep `state <= 14000` chars. Batch `active_track`, `safe_to_click`, and `habit_quality` in ONE request (`output_tokens = 0`).
3. **Sarvam 105B (`/v2/chat/completions`)**: Always set `max_tokens >= 1024` (default `1536`-`2048`).
4. **qwen38-27b**: Pass `reasoning_effort: "none"` for JSON and never use `developer` role.
5. **Saaras / Bulbul / Dictate / Translate**: `saaras:v4`, `bulbul:v4-flash` persona IDs (fallback `bulbul:v3` + `shubh`), `/v2/dictate` with `or-IN` for Odia, `sarvam-translate:v1` outside Mayura's 11 langs.
6. **Android 14/15 Safety**: Start `SkydiveOverlayService` with `microphone|specialUse` (never `mediaProjection` without prior consent token) so real Android 14/15 phones never hit `SecurityException`.
7. **All 8 Tracks Equal**: `01_read_books` through `08_beta_arena` are equal peer rings.

## Verification Commands
- Shared KMP unit tests: `./gradlew :shared:testDebugUnitTest --no-daemon`
- Signed Android Release APK: `./gradlew :androidApp:assembleRelease --no-daemon`
