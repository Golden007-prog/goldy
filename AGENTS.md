# AGENTS.md — Goldy Skydive v2.0 / GoldenSankalp 8x (`Golden007-prog/goldy`)

Shared source-of-truth for Google Antigravity IDE and OpenAI Codex CLI.

## Architecture (Native Kotlin Multiplatform Mobile Application)
- **Shared Core & Compose Multiplatform Glassmorphism UI (`shared/`)**: 85%+ of app code (`commonMain`, `androidMain`, `iosMain`) compiled natively for Android JVM 17 bytecode and iOS ARM64 static `SankalpShared.framework`. Contains all 8 equal tracks, 22 scheduled Indian languages + `en-IN`, legacy 440-feature catalog (`F-001`–`F-440`), **1,040 Ambient Background Workflows (`Catalog1040.kt`, `W-0001`–`W-1040`, 130 per track × 8 tracks)**, `WorkflowEngine` + `ViewportSentenceExtractor`, 64-bit `FrameDeltaGate` pHash engine, Chapter 26 `PhoneticWordResolver`, Ktor + Supabase Realtime WebSocket repository, and complete Obsidian/Alabaster Glassmorphism & Motion UI (`GoldyGlassTheme.kt`, `GoldyMotionComponents.kt`, `GoldenSankalpApp.kt`, `WorkflowAtlasScreen.kt`, `RelayAndStageScreen.kt`, `VoxaArenaScreen.kt`).
- **Native Android App (`androidApp/`)**: Package `in.goldenskaraoke.sankalp`. Minimal-Optimal Dual-Window Glass Overlay (`SkydiveOverlayService`: razor-thin `2.5dp` shimmering `AmbientEdgeGlowBar` + `72dp×10dp` micro-handle -> gliding `26dp` smoked-glass `GoldyAmbientCapsule` with 6s auto-fade, `350ms` cyan touch ripple, warm gold `PAYMENT_GUARD_STOP` ring, and `0ms` double-tap emergency stop), `SankalpAccessibilityService` (<4ms UI tree + `prismNoulProb >= 0.90` guarded tap gate), `ZeroTouchReadingDaemon`, `CrossAppActionAgent` (BookMyShow/Swiggy/Zomato/IRCTC/Uber/Namma Yatri/DigiLocker), `GoldyCallScreeningService` (`RoleManager.ROLE_CALL_SCREENING` bilingual busy relay + zero-OTP shield), `UniversalCameraHudController` (8-mode top-bezel camera AR bar clearing bottom 164dp shutter), native Credential Manager + `goldensankalp://auth/callback`, 16kHz PCM WAV mic, `MediaPlayer` Bulbul TTS, signed V2/V3 release APK.
- **Native iOS App (`iosApp/`)**: Bundle `in.goldenskaraoke.sankalp.ios`. XcodeGen (`project.yml`) SwiftUI host wrapping `SankalpShared.MainViewController()`, `BroadcastExtension` (`SampleHandler.swift` ReplayKit 1.25fps `0.25x` downsampler inside `autoreleasepool` <15MB RAM), and `LiveActivityExtension` (`SankalpLiveActivity.swift` Obsidian-Aura Dynamic Island & Lock Screen ActivityKit HUD). Built automatically on `macos-15` GitHub Actions runner into `.ipa`.
- **All-In Supabase Backend (`supabase/`)**: Project `rxtwlaxkkmbhjfrldchi` (`eu-central-1`). 14 RLS-protected tables including **`public.workflow_registry` (`1,040` seeded rows)** + `UNLOGGED edge_prompt_cache`, `supabase_vault` BYOK + encrypted system master key, Storage (`private-docs`, `public-reels`), Realtime, IST `pg_cron`, and 3 active Deno Edge Functions (`skydive-router` v2 with `zero_touch_read` + `cross_app_step` + `call_busy_relay`, `media-doc-worker`, `voice-cron-dispatcher`).
- **GCP Google Sign-In Only**: Project `goldy-518810` (`oikantik39@gmail.com`) strictly for OAuth 2.0 Client IDs (`openid email profile` + optional `drive.file`).
- **Installer & Deep-Link Portal (`vercel-portal/`)**: Deployed to `https://goldenskaraoke.in` strictly for mobile APK/IPA download + QR, `assetlinks.json`, `apple-app-site-association`, `goldensankalp://auth/callback` OAuth bounce, and `/api/og` share cards (not a webapp).

## Hard Guardrails
1. **ZERO SECRETS IN REPO**: Never commit `.env*`, `.jks`, `.keystore`, `keystore.properties`, or `SARVAM_MASTER_API_KEY`.
2. **Sarvam Prism (`/v2/systemone`)**: Text-only, never send `images`, `temperature`, `max_tokens`, or `stream`. Keep `state <= 14000` chars (`output_tokens = 0`).
3. **Sarvam 105B (`/v2/chat/completions`)**: Always set `max_tokens >= 1024`.
4. **qwen38-27b**: Pass `reasoning_effort: "none"` for JSON and never use `developer` role.
5. **Saaras / Bulbul / Dictate / Translate**: `saaras:v4`, `bulbul:v4-flash` persona IDs (fallback `bulbul:v3` + `shubh`), `/v2/dictate` with `or-IN` for Odia, `sarvam-translate:v1` outside Mayura's 11 langs.
6. **Android 14/15 Safety**: Start `SkydiveOverlayService` with `microphone|specialUse` (never `mediaProjection` without prior consent token).
7. **Hard Financial & OTP Firewall**: Always enforce `PAYMENT_GUARD_STOP` (`prismNoulProb < 0.90` or Pay/UPI/OTP/Checkout screens) and block 4–8 digit banking OTP relays (`W-0752`).
8. **All 8 Tracks Equal**: `01_read_books` through `08_beta_arena` are equal peer rings (`130` workflows each = `1,040`).

## Verification Commands
- Shared KMP unit tests: `./gradlew :shared:testDebugUnitTest --no-daemon`
- Signed Android Release APK: `./gradlew :androidApp:assembleRelease --no-daemon`
