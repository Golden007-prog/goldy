# AGENTS.md — Goldy v4.0 Fully Touchless AI Companion (`Golden007-prog/goldy`)

Shared source-of-truth for Google Antigravity IDE and OpenAI Codex CLI.

## Architecture (Native Kotlin Multiplatform Mobile Application)
- **Shared Core & Compose Multiplatform Glassmorphism UI (`shared/`)**: 85%+ of app code (`commonMain`, `androidMain`, `iosMain`) compiled natively for Android JVM 17 bytecode and iOS ARM64 static `SankalpShared.framework`.
  - **Consumer v4.0 Brain & Models**: `brain/Touchless40kRegistry.kt` (`16` domains × `13` contexts, `208` subagents, `41,577` scenarios in `docs/GOLDY_40000_TOUCHLESS_SCENARIOS.md`), `brain/BixbySkydiveBrain.kt` (`108` subagents, `10,799` ideas in `docs/GOLDY_10800_BIXBY_SKYDIVE_IDEAS.md`), `model/ConsumerModels.kt`, `network/ConsumerApiExtensions.kt` (`createSarvamVoiceClone`, `explainKindleSentence`, pure-Kotlin `bytesToBase64`, Supabase JWT auth & consumer AI endpoints).
  - **Consumer Glassmorphism UI**: `AuthAndOnboardingScreens.kt` (Gate 1 `GoogleSignInScreen` + Gate 2 3-step `PersonalOnboardingScreen`), `GoldenSankalpApp.kt` (5 clean tabs: `Goldy`, `Voice`, `Life`, `Family`, `Post` + detached Mic FAB + Profile sheet), `TouchlessVoiceHubScreen.kt` (12s Voice Clone & Owner Lock, SIM/WhatsApp Call Autopilot + live test triggers, Auto-Snap Camera, Kindle Sentence Explainer, Phone Permissions Checklist, Searchable 41,600+ Scenarios), `LifeHubScreens.kt` (`Books`, `Gym`, `Save`, `Skills`, `Focus`), `FamilyAndPostScreens.kt`, `GoldyGlassTheme.kt`, `GoldyMotionComponents.kt`.
  - **Platform Bridges**: `PlatformBridge.kt` / `.android.kt` / `.ios.kt` with permissions checklist, voiceprint enroll/lock, always-listening toggle, call autopilot config, simulated incoming call trigger, CameraX auto-snap launcher, `placePhoneCall`, `openWhatsAppChat`, `scheduleLocalReminder`, plus pure-Kotlin `encodeUrlParam` & `normalizeWhatsAppDigits`.
- **Native Android App (`androidApp/`)**: Package `in.goldenskaraoke.sankalp`, app label **`Goldy`** (`versionCode = 5`, `versionName = "4.0.1"`).
  - **Touchless v4.0.1 Services**: `AndroidAudioCoordinator` (process-wide singleton `MediaPlayer` + manual `AudioRecord` + background-VAD pause/resume/emergency-stop hooks), `VoiceIdentityVerifier.kt` (on-device voiceprint + reference WAV storage), `PhoneVoiceController.kt` (local OS actions + `PAYMENT_GUARD_STOP` + `0 ms` `"Goldy stop"` + Kindle/Camera/Start Talking routes), `GoldyClonedCallAutopilot.kt` (SIM/WhatsApp auto-answer + hardware mute only on real calls + safe `PREVIEW MODE` simulation + `0 ms` `onUserStartTalking()`), `GoldyNotificationListenerService.kt` (WhatsApp `CATEGORY_CALL` auto-answer), `GoldyTouchlessVoiceEngine.kt` (single steady `AudioRecord` VAD stream -> `saaras:v4`, zero `SpeechRecognizer` cycling, off until enabled via `always_listen_v41`), `TouchlessCameraVisionActivity.kt` (CameraX auto-snap rear viewfinder -> `gemma4` product & how-to vision with markdown stripping).
  - **Core Services**: `SkydiveOverlayService` (slim `2.5dp` edge bar -> opaque smoked-glass capsule & solid dark-glass `CallTakeoverCard` with emerald `"Start Talking"` + `"Talk For Me"` + real `assistant_chat` routing), `SankalpAccessibilityService`, `ZeroTouchReadingDaemon`, `CrossAppActionAgent`, `GoldyCallScreeningService`, `NotificationHelper`, `MainActivity`.
- **Native iOS App (`iosApp/`)**: Bundle `in.goldenskaraoke.sankalp.ios`, display name **`Goldy`** (`4.0.1`, build `5`). XcodeGen SwiftUI host wrapping `SankalpShared.MainViewController()`, `BroadcastExtension`, and `LiveActivityExtension`.
- **All-In Supabase Backend (`supabase/`)**: Project `rxtwlaxkkmbhjfrldchi` (`eu-central-1`). Migrations `001`–`006` (`005_consumer_life_os.sql` + `006_touchless_voice_os.sql`: `user_voice_clones`, `touchless_scenario_clusters` [`208` clusters, `41,577` scenarios]). Active Edge Functions:
  - `skydive-router` **v4** (`verify_jwt: false`): adds `cloned_call_agent_turn` (SIM/WhatsApp call autopilot + `/text-lid` + OTP shield + `/voices/clone`) and `kindle_sentence_explain` alongside v3 auth & consumer AI routes.
  - `media-doc-worker` **v2** (`verify_jwt: false`): `create_voice_clone`, `cloned_voice_speak`, `saaras_transcribe` (`saaras:v4`), `dictate_clean` (`dictate-v1`), `camera_product_howto` (`gemma4` vision).
  - `voice-cron-dispatcher`.
- **GCP Google Sign-In**: Project `goldy-518810` (`oikantik39@gmail.com`). `skydive-router` bridges Google sign-in directly into genuine RLS-authenticated Supabase `auth.users` JWTs.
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
