# AGENTS.md — Goldy v3.0 Everyday Hands-Free AI Companion (`Golden007-prog/goldy`)

Shared source-of-truth for Google Antigravity IDE and OpenAI Codex CLI.

## Architecture (Native Kotlin Multiplatform Mobile Application)
- **Shared Core & Compose Multiplatform Glassmorphism UI (`shared/`)**: 85%+ of app code (`commonMain`, `androidMain`, `iosMain`) compiled natively for Android JVM 17 bytecode and iOS ARM64 static `SankalpShared.framework`.
  - **Consumer v3.0 Brain & Models**: `brain/BixbySkydiveBrain.kt` (distilled from 108 subagents / 10,799 ideas in `docs/GOLDY_10800_BIXBY_SKYDIVE_IDEAS.md`), `model/ConsumerModels.kt` (profile age calc, forgiving adaptive gym logic, curated real skill links for Video Editing / AI & ML / Coding / Finance / Law), `network/ConsumerApiExtensions.kt` (real Supabase JWT session auth + consumer AI endpoints).
  - **Consumer Glassmorphism UI**: `AuthAndOnboardingScreens.kt` (Gate 1 `GoogleSignInScreen` + Gate 2 3-step `PersonalOnboardingScreen`), `GoldenSankalpApp.kt` (4 clean tabs: `Goldy`, `Life`, `Family`, `Post` + detached Mic FAB + Profile sheet), `LifeHubScreens.kt` (`Books`, `Gym`, `Save`, `Skills`, `Focus`), `FamilyAndPostScreens.kt` (`Family` dial/WhatsApp/greeting scheduler + `Post` Buffer queue), `GoldyGlassTheme.kt`, `GoldyMotionComponents.kt`.
  - **Platform Bridges**: `PlatformBridge.kt` / `.android.kt` / `.ios.kt` with `getLocalPref`, `setLocalPref`, `placePhoneCall`, `openWhatsAppChat`, `scheduleLocalReminder`, plus pure-Kotlin `encodeUrlParam` & `normalizeWhatsAppDigits`.
- **Native Android App (`androidApp/`)**: Package `in.goldenskaraoke.sankalp` (`versionCode = 3`, `versionName = "3.0.0"`). `SkydiveOverlayService` (slim `2.5dp` edge bar -> `26dp` smoked-glass capsule with `PAYMENT_GUARD_STOP` ring & `0ms` double-tap stop), `SankalpAccessibilityService`, `ZeroTouchReadingDaemon`, `CrossAppActionAgent`, `GoldyCallScreeningService`, `NotificationHelper` (overlay + reminders channels), `MainActivity`.
- **Native iOS App (`iosApp/`)**: Bundle `in.goldenskaraoke.sankalp.ios`. XcodeGen SwiftUI host wrapping `SankalpShared.MainViewController()`, `BroadcastExtension`, and `LiveActivityExtension`.
- **All-In Supabase Backend (`supabase/`)**: Project `rxtwlaxkkmbhjfrldchi` (`eu-central-1`). Migrations `001`–`005` (`005_consumer_life_os.sql`: `user_onboarding_profiles`, `user_books`, `gym_flexible_state`, `upcoming_life_events`, `money_watchlist_offers`, `skill_progress_items`, `focus_daily_tasks`, `family_circle_contacts`, `scheduled_family_greetings`, `social_buffer_posts`, and seeded `skydive_idea_clusters` [`108` rows, `10,799` ideas]). Active Edge Functions: `skydive-router` v3 (`google_auth_session`, `google_email_instant_session`, `assistant_chat`, `smart_buy_advisor`, `adaptive_gym_coach`, `role_goal_next_action`, `compose_family_greeting`, `compose_buffer_post`, `zero_touch_read`, `cross_app_step`, `call_busy_relay`), `media-doc-worker`, `voice-cron-dispatcher`.
- **GCP Google Sign-In**: Project `goldy-518810` (`oikantik39@gmail.com`). Note: Supabase `external.google` toggle is `false` on `rxtwlaxkkmbhjfrldchi`; `skydive-router` v3 bridges Google sign-in directly into genuine RLS-authenticated Supabase `auth.users` JWTs.
- **Installer & Deep-Link Portal (`vercel-portal/`)**: Deployed to `https://goldenskaraoke.in` strictly for mobile APK/IPA download, `assetlinks.json`, `apple-app-site-association`, `goldensankalp://auth/callback`, and `/api/og`.

## Hard Guardrails
1. **ZERO SECRETS IN REPO**: Never commit `.env*`, `.jks`, `.keystore`, `keystore.properties`, or `SARVAM_MASTER_API_KEY`.
2. **ZERO DEVELOPER JARGON IN CONSUMER UI**: Keep Sarvam model names, raw `W-XXXX` IDs, `Prism noul`, `"VOXA Arena"`, and telemetry strictly out of the everyday user UI.
3. **Sarvam Prism (`/v2/systemone`)**: Text-only; no `images`, `temperature`, `max_tokens`, or `stream`. Keep `state <= 14000` chars (`output_tokens = 0`).
4. **Sarvam 105B (`/v2/chat/completions`)**: Always set `max_tokens >= 1024`.
5. **Saaras / Bulbul / Dictate / Translate**: `saaras:v4`, `bulbul:v4-flash` persona IDs (fallback `bulbul:v3` + `shubh`), `/v2/dictate` with `or-IN` for Odia, `sarvam-translate:v1` outside Mayura's 11 langs.
6. **Android 14/15 Safety**: Start `SkydiveOverlayService` with `microphone|specialUse` (never `mediaProjection` without prior consent token).
7. **Hard Financial & OTP Firewall**: Always enforce `PAYMENT_GUARD_STOP` (`prismNoulProb < 0.90` or Pay/UPI/OTP/Checkout screens) and block 4–8 digit banking OTP relays.

## Verification Commands
- Shared KMP unit tests: `./gradlew :shared:testDebugUnitTest --no-daemon`
- Signed Android Release APK: `./gradlew :androidApp:assembleRelease --no-daemon`
