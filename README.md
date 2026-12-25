# Goldy v4.0.1 — Fully Touchless Voice-Controlled AI Companion (`Golden007-prog/goldy`)

**Native Kotlin Multiplatform Mobile Application for Android & iOS** — A zero-cycling, fully touchless Gemini / Bixby + Skydive personal AI companion named **`Goldy`**, built for everyday life **and** accessibility users (hands-busy cooking/driving, elders, blind/low-vision, motor/tremor, one-handed, ADHD/fatigue). Powered by **Supabase Auth + Postgres (`rxtwlaxkkmbhjfrldchi`)**, **GCP Google Sign-In (`goldy-518810`)**, and **all 11 Sarvam AI products** operating invisibly across **22 scheduled Indian languages + `en-IN`**.

> **Pure Native Mobile App (Android Kotlin APK + iOS KMP/Swift ARM64 IPA)** — not a webapp. `https://goldenskaraoke.in` strictly serves the mobile installer card, App Links (`assetlinks.json`), iOS Universal Links (`apple-app-site-association`), OAuth deep-link bounce (`goldensankalp://auth/callback`), and dynamic OpenGraph share cards (`/api/og`).

## Download & Install
- **Latest Native Releases (v4.0.1 APK + iOS IPA):** [github.com/Golden007-prog/goldy/releases/latest](https://github.com/Golden007-prog/goldy/releases/latest)
- **Installer Portal:** [https://goldenskaraoke.in](https://goldenskaraoke.in)

## What's Fixed in v4.0.1 (Mic Cycling & End-to-End Usability)
- **Zero Mic ON/OFF Cycling (`GoldyTouchlessVoiceEngine` v2)**: Replaced Android's cyclic `SpeechRecognizer` restart loop with a **single steady `AudioRecord` VAD stream** (`VOICE_RECOGNITION` with `MIC` fallback, 100ms frames, 500ms pre-roll, adaptive noise floor, self-trigger mute during TTS/manual recording) calling Sarvam `saaras:v4`. Off by default until explicitly enabled in **Voice**.
- **Process-Wide `AndroidAudioCoordinator`**: One shared `MediaPlayer` and one shared manual `AudioRecord` across `MainActivity`, `SkydiveOverlayService`, `TouchlessCameraVisionActivity`, and `GoldyClonedCallAutopilot` — eliminating cross-instance audio leaks, mic contention, and background `Stop` bugs.
- **Real Mic FAB Push-to-Talk (`saaras:v4`)**: Replaced hardcoded text with live audio recording → `saaras_transcribe` → local OS/Camera/Kindle/Stop routing or live `assistant_chat`, with distinct `Listening` / `Thinking` states and `Cancel`.
- **Safe Call Preview Mode & Crisp `Stop`**: `Test WhatsApp Call` / `Test SIM Call` never mute the hardware mic (`PREVIEW MODE` badge), red **Stop** immediately turns off Always Listen without flashing `"Mic Live"`, and overlay `NeedsAssistant` answers via `skydive-router`.
- **UI Polish**: Global auto-dismissing feedback toast across all 5 tabs, 12s live Voice Clone countdown + **`Hear My Cloned Voice`** preview, **`App Info`** shortcut for Android 14 Restricted Settings, and clean markdown-stripped scrollable CameraX results.
- **Repo Sync**: Synced local `supabase/functions/media-doc-worker/index.ts` to active v2 deployment.

## What's New in v4.0.0
1. **App Renamed to `Goldy`** (`versionCode = 4`, `versionName = "4.0.0"`, Android `strings.xml` + iOS `Info.plist`).
2. **Cloned-Voice SIM & WhatsApp Call Autopilot (`GoldyClonedCallAutopilot`, `GoldyNotificationListenerService`)**:
   - Record a 10–12s voice sample to clone your voice via **Sarvam Content Studio** (`/voices/create` + `/voices/clone`).
   - On incoming **WhatsApp** or **SIM voice calls**, Goldy auto-answers, **blocks your mic (`isMicrophoneMute = true`)**, detects caller language (`/text-lid`), speaks in **your cloned voice** in the caller's native language (*"Give Me 1 Min"* or *"Busy Assistant"*), and blocks OTP/banking scam relays.
   - Displays a solid dark-glass floating **Call Takeover Card** with emerald **`Start Talking`** (stops AI speech & unmutes your mic in `0 ms`) and **`Talk For Me`**.
3. **Owner-Only Voice Lock & `0 ms` `"Goldy stop"` (`VoiceIdentityVerifier`, `GoldyTouchlessVoiceEngine`)**:
   - Continuous `"Hey Goldy"` hands-free listening with partial-result `0 ms` **`"Goldy stop"`** emergency halt.
   - Optional on-device voiceprint lock recognizes **only the owner's voice** and ignores background TV or other speakers.
4. **Full Touchless OS Control (`PhoneVoiceController`)**:
   - Local voice control for opening installed apps, Home/Back/Recents/Notifications, scrolling, swiping, volume/mute, flashlight, and tapping labeled controls (with hard `PAYMENT_GUARD_STOP`).
5. **Kindle / Browser Tab / PDF Touchless Sentence Explainer**:
   - Say *"Hey Goldy, I can't understand this sentence..."* while reading any book, tab, or PDF — matches viewport text and explains meaning + key words aloud in your native language (`skydive-router` v4 `kindle_sentence_explain`).
6. **Touchless Auto-Snap Camera Product & How-To Vision (`TouchlessCameraVisionActivity`)**:
   - CameraX live rear viewfinder auto-captures after ~1.25s with zero shutter tap, identifies the product + safety cautions + 3 how-to steps via Token Factory `gemma4` Vision (`media-doc-worker` v2 `camera_product_howto`), and speaks aloud.
7. **208 Subagents -> `41,577` Touchless Android Scenarios**:
   - Exported to [`docs/GOLDY_40000_TOUCHLESS_SCENARIOS.md`](docs/GOLDY_40000_TOUCHLESS_SCENARIOS.md) (`16 domains × 13 contexts`, `416` flagship workflows) and seeded into Supabase `public.touchless_scenario_clusters` (`208` clusters, `41,577` total scenarios).
8. **5 Clean Consumer Tabs + Detached Mic Wake FAB**:
   - **`Goldy`** (Home Orb, Ask bar, Quick Capsules, Hands-Free Helpers) · **`Voice`** (Clone Voice & Owner Lock, Call Autopilot + live test triggers, Auto-Snap Camera, Kindle Explainer, Phone Permissions Checklist, Searchable 41,600+ Scenarios) · **`Life`** (`Books`, `Gym`, `Save`, `Skills`, `Focus`) · **`Family`** (Dial, WhatsApp, scheduled greetings) · **`Post`** (Buffer social queue).

## Earlier Milestone (v3.0.0)
- **108 Subagents -> 10,799 Bixby/Skydive Ideas** in [`docs/GOLDY_10800_BIXBY_SKYDIVE_IDEAS.md`](docs/GOLDY_10800_BIXBY_SKYDIVE_IDEAS.md) & `public.skydive_idea_clusters`.
- **Real Google Sign-In -> Supabase JWT Auth** (`google_auth_session` / `google_email_instant_session`) + 3-step `PersonalOnboardingScreen`.
- **Zero Developer Jargon** in consumer UI across all 5 Life Hubs, Family, and Post Buffer Queue.

## 11-Product Sarvam AI Integration (Invisible to Users)
| # | Sarvam Product | Model / Endpoint | Consumer Role |
|---|----------------|------------------|---------------|
| 1 | **Sarvam Prism** | `POST /v2/systemone` | Silent routing, impulse-buy risk scoring, and payment/OTP safety gates |
| 2 | **Sarvam 105B** | `POST /v2/chat/completions` | Personalized assistant replies, Kindle sentence explanations, call turns, gym/money/post plans |
| 3 | **Token Factory** | `POST /v2/chat/completions` | Touchless CameraX `gemma4` product & how-to vision |
| 4 | **Saaras v4 STT** | `POST /speech-to-text` | Code-mix multilingual speech understanding (`mode: "codemix"`, keyterms) |
| 5 | **Bulbul TTS** | `POST /text-to-speech` | Warm spoken replies & greetings (`bulbul:v4-flash` / `bulbul:v3` fallback) |
| 6 | **Dictate** | `POST /v2/dictate` | Clean spoken notes (`dictate-v1`, `or-IN` Odia map) |
| 7 | **Mayura / Translate** | `POST /translate`, `/text-lid` | Caller language auto-detection & mother-tongue translation |
| 8 | **Document AI** | `POST /doc-ai/v1/job/parse` | PDF books, labels, medicine strips, and bills |
| 9 | **Voice Agents** | Conversational loop + `pg_cron` | Busy call relay & scheduled IST reminders |
| 10 | **Content Studio** | `POST /voices/create`, `/voices/clone` | 12s owner voice cloning for live calls & family audio postcards |
| 11 | **Cowork** | `POST /v2/responses` | Step-by-step task breakdown & goal next actions |

## Physical Hardware Verification (v4.0.0)
- **Device**: Samsung Galaxy A23 (`SM_A235F`, Android 14 / SDK 34, `RZ8T50YNPMF`)
- **Build**: Signed V2/V3 release APK (`versionCode = 4`, `versionName = "4.0.0"`, `application-label: 'Goldy'`), **11/11 KMP unit tests passing**, **`0` crashes** in `AndroidRuntime:E`.
- **Live Edge Smoke Tests**: `cloned_call_agent_turn` (auto-detected `bn-IN`, `188 KB` WAV), OTP scam shield (`otpBlocked: true`, `0` digits leaked, `541 KB` WAV), `kindle_sentence_explain` (`hi-IN`, `376 KB` WAV).
- **2-Pass Visual & Live Camera QA**: Verified `Goldy` Home 5-icon dock, `Voice` Touchless Hub, opaque floating `Mic Live` & `Call Takeover` overlays, live **Auto-Snap CameraX** real-world bottle scan (**The Man Company Hero** perfume identified with cautions + 3 usage steps, zero shutter tap), `6/7` pre-granted permissions (Accessibility requires user one-tap toggle via Android 14 Restricted Settings), and plain-English scenario explorer.

## Build & Test
```bash
./gradlew :shared:testDebugUnitTest --no-daemon
./gradlew :androidApp:assembleRelease --no-daemon
```
