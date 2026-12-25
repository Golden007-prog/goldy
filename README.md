# GoldenSankalp 8x (`Golden007-prog/goldy`)

**Native Kotlin Multiplatform Application for Android & iOS** — 440 Vernacular Features across all 8 equal Sarvam AI Year-End Hackathon tracks & 22 scheduled Indian languages, powered by **all 11 Sarvam AI products** and an All-In Supabase backend.

> **Pure Native Mobile App (Android Kotlin APK + iOS KMP/Swift ARM64 IPA)** — not a webapp. `https://goldenskaraoke.in` strictly serves the mobile installer card, App Links (`assetlinks.json`), iOS Universal Links (`apple-app-site-association`), OAuth deep-link bounce (`goldensankalp://auth/callback`), and dynamic OpenGraph share cards (`/api/og/[handle]`).

## Download & Install
- **Latest Native Releases (APK + iOS IPA):** [github.com/Golden007-prog/goldy/releases/latest](https://github.com/Golden007-prog/goldy/releases/latest)
- **Installer Portal:** [https://goldenskaraoke.in](https://goldenskaraoke.in)

### Physical Android Phone (Android 12–15)
1. Download `GoldenSankalp8x-Android.apk` from Releases and install.
2. On Android 13–15 sideloads, enable Restricted Settings: **Settings → Apps → GoldenSankalp 8x → ⋮ → Allow restricted settings**.
3. Grant **Display over other apps**, **Accessibility**, **Microphone**, and **Camera** permissions.
4. Tap **Launch HUD** to mount the Dual-Window Split Overlay (`FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE` click-through ink canvas + draggable pill). Double-tap the pill to stop in `0 ms`.

### Physical iPhone (iOS 16.2+)
1. Download `GoldenSankalp8x-iOS-arm64.ipa` (built automatically by GitHub Actions on `macos-15`).
2. Install via **Sideloadly / AltStore / SideStore** from Windows or **Xcode** on macOS.
3. Trust the developer profile in **Settings → General → VPN & Device Management**.

---

## 11-Product Sarvam AI Code Map (For Hackathon Judges & Automated Scanner)

| # | Sarvam Product | Model / Endpoint | Code Location |
|---|----------------|------------------|---------------|
| 1 | **Sarvam Prism** | `POST /v2/systemone` (`sarvam-prism`) | [`supabase/functions/skydive-router/index.ts`](supabase/functions/skydive-router/index.ts) & [`SarvamSupabaseRepository.kt`](shared/src/commonMain/kotlin/in/goldenskaraoke/sankalp/network/SarvamSupabaseRepository.kt) |
| 2 | **Sarvam 105B** | `POST /v2/chat/completions` (`sarvam-105b`, `sarvam-105b-conversations`) | [`supabase/functions/skydive-router/index.ts`](supabase/functions/skydive-router/index.ts) |
| 3 | **Token Factory** | `POST /v2/chat/completions` (`gemma4`, `qwen38-27b`, `deepseekv4.1-flash-1214`, `glm5.3-flash`) | [`supabase/functions/skydive-router/index.ts`](supabase/functions/skydive-router/index.ts) & [`media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |
| 4 | **Saaras v4 STT** | `POST /speech-to-text` (`saaras:v4`, 23 langs + word timestamps) | [`supabase/functions/media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |
| 5 | **Bulbul TTS** | `POST /text-to-speech` (`bulbul:v4-flash` persona IDs + `bulbul:v3` fallback) | [`supabase/functions/skydive-router/index.ts`](supabase/functions/skydive-router/index.ts) |
| 6 | **Dictate** | `POST /v2/dictate` (`dictate-v1`, `or-IN` Odia map) | [`shared/.../SankalpModels.kt`](shared/src/commonMain/kotlin/in/goldenskaraoke/sankalp/model/SankalpModels.kt) & [`media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |
| 7 | **Mayura / Translate** | `POST /translate` (`mayura:v1` + `sarvam-translate:v1`), `/transliterate`, `/text-lid` | [`supabase/functions/media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |
| 8 | **Document AI** | `POST /doc-ai/v1/job/parse` (`sarvam-vision-v1`) + `gemma4` Vision AR | [`supabase/functions/media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |
| 9 | **Voice Agents** | Conversational loop + Supabase `pg_cron` IST quiet-hours dispatcher | [`supabase/functions/voice-cron-dispatcher/index.ts`](supabase/functions/voice-cron-dispatcher/index.ts) |
| 10 | **Content Studio** | `POST /voices/clone`, `/dubbing/jobs`, `/voices/watermark/detect` | [`supabase/functions/media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |
| 11 | **Cowork** | `POST /v2/responses` (stateless multi-step task runner) | [`supabase/functions/media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |

---

## Architecture Highlights
- **Shared Kotlin Multiplatform Core (`shared/`)**: 85%+ shared code — 8 equal track rings, 22 Indian languages + `en-IN`, complete 440-feature catalog (`F-001`–`F-440`), 64-bit `FrameDeltaGate` pHash engine, Chapter 26 `PhoneticWordResolver`, Ktor + Supabase Realtime WebSocket (20s NAT64 heartbeat), and Compose Multiplatform 5-tab UI.
- **Native Android (`androidApp/`)**: `SkydiveOverlayService` (Dual-Window Split Overlay, Android 14/15 safe `specialUse` foreground service), `SankalpAccessibilityService` (`<4ms` node tree + `prismNoulProb >= 0.90` guarded tap gate), `UniversalCameraHudController` (dynamic detection of Samsung/Pixel/Xiaomi/IG/Snapchat/WhatsApp cameras), `AudioRecord` 16kHz PCM WAV mic, `MediaPlayer` Bulbul TTS, Google Credential Manager.
- **Native iOS (`iosApp/`)**: SwiftUI host wrapping `SankalpShared.MainViewController()`, ReplayKit `BroadcastExtension` (`0.25x` downsampling in `autoreleasepool`, ~14 MB RAM vs 50 MB Jetsam ceiling), and `ActivityKit` Dynamic Island Live Activity HUD.
- **All-In Supabase (`rxtwlaxkkmbhjfrldchi`)**: 13 RLS-protected tables + `UNLOGGED edge_prompt_cache`, `supabase_vault` BYOK + encrypted system master key, Storage (`private-docs`, `public-reels`), Realtime, IST `pg_cron`, and 3 active Deno Edge Functions.
- **Google Sign-In (`goldy-518810`)**: Strictly OAuth 2.0 Client IDs (`openid email profile` + optional `drive.file`) routed to Supabase Auth.

## GCP Google Sign-In Setup (`goldy-518810` / `oikantik39@gmail.com`)
- **Redirect URI (Web Client):** `https://rxtwlaxkkmbhjfrldchi.supabase.co/auth/v1/callback`
- **Android Package:** `in.goldenskaraoke.sankalp`
- **Android Release SHA-1:** `97:00:7A:9E:D6:4D:47:DE:28:98:47:40:A6:2B:64:DD:9D:60:96:11`
- **Android Release SHA-256:** `AF:B4:AE:AC:2C:86:42:98:97:38:54:06:C9:FC:75:8A:CD:8B:44:E2:FC:6A:CE:A0:3A:32:1B:B8:2B:1B:90:0A`
- **iOS Bundle ID:** `in.goldenskaraoke.sankalp.ios`
- **Deep Link Scheme:** `goldensankalp://auth/callback`

## Build & Verify
```bash
# Run KMP unit tests (440 features, 22+1 languages, pHash gate, phonetic stumble detector)
./gradlew :shared:testDebugUnitTest --no-daemon

# Compile signed Android release APK
./gradlew :androidApp:assembleRelease --no-daemon
```
