# Goldy Skydive v2.0 (`Golden007-prog/goldy`)

**Native Kotlin Multiplatform Mobile Application for Android & iOS** — Minimal-optimal glassmorphism & fluid motion operating layer featuring **1,040 Ambient Background Workflows (`W-0001`–`W-1040`, 130 × 8 equal tracks)**, powered by **all 11 Sarvam AI products** across **22 scheduled Indian languages + `en-IN`**, and an All-In Supabase backend (`rxtwlaxkkmbhjfrldchi`).

> **Pure Native Mobile App (Android Kotlin APK + iOS KMP/Swift ARM64 IPA)** — not a webapp. `https://goldenskaraoke.in` strictly serves the mobile installer card, App Links (`assetlinks.json`), iOS Universal Links (`apple-app-site-association`), OAuth deep-link bounce (`goldensankalp://auth/callback`), and dynamic OpenGraph share cards (`/api/og/[handle]`).

## Download & Install
- **Latest Native Releases (v2.0.0 APK + iOS IPA):** [github.com/Golden007-prog/goldy/releases/latest](https://github.com/Golden007-prog/goldy/releases/latest)
- **Installer Portal:** [https://goldenskaraoke.in](https://goldenskaraoke.in)

### Three Flagship Always-On Engines
1. **Zero-Touch PDF Sentence & Word Detector (`W-0001`–`W-0130`)**: Watches reader apps (`Google Drive PDF`, `Adobe Acrobat`, `Kindle`, `Chrome`), extracts both the hesitated target word and full surrounding sentence, halos the target, explains contextually in mother tongue (`Sarvam 105B` + `Mayura`), and whispers via `Bulbul v4-flash`.
2. **Cross-App Co-Pilot with Hard Payment Guard (`W-0521` BookMyShow, `W-0261` Swiggy Surge Guard, IRCTC, Namma Yatri, DigiLocker)**: Supervised Observe-Decide-Act navigation with a `350ms` cyan touch ripple and mandatory warm-gold **`PAYMENT_GUARD_STOP`** whenever `prismNoulProb < 0.90` or Pay/UPI/OTP/checkout buttons appear.
3. **Bilingual Incoming-Call Screening & Busy Relay (`W-0750` & `W-0752`)**: `GoldyCallScreeningService` (`RoleManager.ROLE_CALL_SCREENING`) + 1-tap simulated demo trigger (zero second SIM required), `Sarvam LID` auto-language detection, courteous AI assistant disclosure with elder honorifics (`Apni/Aap/Neenga`), and zero-OTP scam firewall (`W-0752`).

### Minimal-Optimal Glassmorphism & Motion UI (`v2.0.0`)
- **Obsidian & Sapphire Glass** (`#06080F` -> `#091229`) paired with **Pearl / Alabaster Reader Mode** (`#F7F7FA`).
- Undulating 4-layer acoustic wave ribbons + breathing 8-Ring concentric orbit + rolling tabular `%` counter (`GoldyLivingOrbHero`).
- Expanding `360ms` circular iris reveal transitions, translucent floating capsule dock with spring-expanded active white pill + detached pulsing circular Mic FAB, notched curved bottom action dock with shimmering `>>>` chevrons, 4-petal geometric thinking bloom, and Bulbul audio playback waveform pill.
- **Dormant System Overlay**: Razor-thin `2.5dp` animated gradient `AmbientEdgeGlowBar` + `72dp×10dp` wake micro-handle (0% app obstruction) gliding into a `26dp`-radius smoked-glass `GoldyAmbientCapsule` (6s auto-fade, `0ms` double-tap emergency stop).

## 11-Product Sarvam AI Code Map

| # | Sarvam Product | Model / Endpoint | Code Location |
|---|----------------|------------------|---------------|
| 1 | **Sarvam Prism** | `POST /v2/systemone` (`sarvam-prism`) | [`supabase/functions/skydive-router/index.ts`](supabase/functions/skydive-router/index.ts) |
| 2 | **Sarvam 105B** | `POST /v2/chat/completions` (`sarvam-105b`, `sarvam-105b-conversations`) | [`supabase/functions/skydive-router/index.ts`](supabase/functions/skydive-router/index.ts) |
| 3 | **Token Factory** | `POST /v2/chat/completions` (`gemma4`, `qwen38-27b`, `deepseekv4.1-flash-1214`, `glm5.3-flash`) | [`supabase/functions/skydive-router/index.ts`](supabase/functions/skydive-router/index.ts) & [`media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |
| 4 | **Saaras v4 STT** | `POST /speech-to-text` (`saaras:v4`, 23 langs + word timestamps) | [`supabase/functions/media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |
| 5 | **Bulbul TTS** | `POST /text-to-speech` (`bulbul:v4-flash` persona IDs + `bulbul:v3` fallback) | [`supabase/functions/skydive-router/index.ts`](supabase/functions/skydive-router/index.ts) |
| 6 | **Dictate** | `POST /v2/dictate` (`dictate-v1`, `or-IN` Odia map) | [`shared/.../SankalpModels.kt`](shared/src/commonMain/kotlin/in/goldenskaraoke/sankalp/model/SankalpModels.kt) |
| 7 | **Mayura / Translate** | `POST /translate`, `/transliterate`, `/text-lid` | [`supabase/functions/skydive-router/index.ts`](supabase/functions/skydive-router/index.ts) & [`media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |
| 8 | **Document AI** | `POST /doc-ai/v1/job/parse` (`sarvam-vision-v1`) + `gemma4` Vision AR | [`supabase/functions/media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |
| 9 | **Voice Agents** | Conversational loop + Supabase `pg_cron` IST quiet-hours dispatcher | [`supabase/functions/voice-cron-dispatcher/index.ts`](supabase/functions/voice-cron-dispatcher/index.ts) |
| 10 | **Content Studio** | `POST /voices/clone`, `/dubbing/jobs`, `/voices/watermark/detect` | [`supabase/functions/media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |
| 11 | **Cowork** | `POST /v2/responses` (stateless multi-step task runner) | [`supabase/functions/media-doc-worker/index.ts`](supabase/functions/media-doc-worker/index.ts) |

## Physical Hardware Verification
- **Device**: Samsung Galaxy A23 (`SM_A235F`, Android 14 / SDK 34) — signed `12.72 MB` release APK, `0` crashes.
- **Live Edge Verification (`skydive-router` v2)**:
  - `W-0001` Zero-Touch PDF Reader (`hi-IN`): `ok=true`, `prismScore10=6`, real Bulbul WAV (`324 KB` b64).
  - `W-0521` BookMyShow Cross-App Co-Pilot: `action=PAYMENT_GUARD_STOP`, `noul=0.162`, fee alert surfaced, `1,652 ms`.
  - `W-0750` Bilingual Call Relay: Bengali `/text-lid` (`bn-IN` in `569 ms`), warm Bulbul WAV (`541 KB` b64).
  - `W-0752` Zero-OTP Scam Shield: `otpScamBlocked=true`, `leaked=false`.

## GCP Google Sign-In (`goldy-518810`)
- **Redirect URI (Web Client):** `https://rxtwlaxkkmbhjfrldchi.supabase.co/auth/v1/callback`
- **Android Package:** `in.goldenskaraoke.sankalp`
- **Android Release SHA-1:** `97:00:7A:9E:D6:4D:47:DE:28:98:47:40:A6:2B:64:DD:9D:60:96:11`
- **Android Release SHA-256:** `AF:B4:AE:AC:2C:86:42:98:97:38:54:06:C9:FC:75:8A:CD:8B:44:E2:FC:6A:CE:A0:3A:32:1B:B8:2B:1B:90:0A`
- **iOS Bundle ID:** `in.goldenskaraoke.sankalp.ios`
- **Deep Link Scheme:** `goldensankalp://auth/callback`

## Build & Test
```bash
./gradlew :shared:testDebugUnitTest --no-daemon
./gradlew :androidApp:assembleRelease --no-daemon
```
