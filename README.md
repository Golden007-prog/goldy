# Goldy v3.0 — Everyday Hands-Free AI Companion (`Golden007-prog/goldy`)

**Native Kotlin Multiplatform Mobile Application for Android & iOS** — A clean, zero-jargon Gemini / Bixby + Skydive personal AI companion designed for everyday life **and** exception / accessibility users (hands-busy cooking/driving, elders, blind/low-vision, motor/tremor, one-handed, ADHD/fatigue). Backed by **Supabase Auth + Postgres (`rxtwlaxkkmbhjfrldchi`)**, **GCP Google Sign-In (`goldy-518810`)**, and **all 11 Sarvam AI products** operating invisibly in their right consumer places across **22 scheduled Indian languages + `en-IN`**.

> **Pure Native Mobile App (Android Kotlin APK + iOS KMP/Swift ARM64 IPA)** — not a webapp. `https://goldenskaraoke.in` strictly serves the mobile installer card, App Links (`assetlinks.json`), iOS Universal Links (`apple-app-site-association`), OAuth deep-link bounce (`goldensankalp://auth/callback`), and dynamic OpenGraph share cards (`/api/og`).

## Download & Install
- **Latest Native Releases (v3.0.0 APK + iOS IPA):** [github.com/Golden007-prog/goldy/releases/latest](https://github.com/Golden007-prog/goldy/releases/latest)
- **Installer Portal:** [https://goldenskaraoke.in](https://goldenskaraoke.in)

## What's New in v3.0.0
1. **108 Subagents -> 10,799 Hands-Free Bixby + Skydive Ideas**: Full domain×persona research archive (`9 domains × 12 normal + accessibility personas`, `324` flagship capabilities) documented in [`docs/GOLDY_10800_BIXBY_SKYDIVE_IDEAS.md`](docs/GOLDY_10800_BIXBY_SKYDIVE_IDEAS.md) and seeded into Supabase `public.skydive_idea_clusters` (`108` rows, `10,799` total ideas, `52` exception/accessibility clusters).
2. **Real Google Sign-In + Supabase Auth & 3-Step Personal Setup**:
   - **Gate 1 (`GoogleSignInScreen`)**: Google Sign-In backed by `skydive-router` v3 (`google_auth_session` & `google_email_instant_session`) issuing genuine RLS-authenticated Supabase `auth.users` JWT sessions.
   - **Gate 2 (`PersonalOnboardingScreen`)**: Friendly 3-step onboarding capturing Name, Gender, Birthday (with live age calculation), Preferred Language, Dream Role / Path (`Footballer / Athlete`, `Scientist`, `Lawyer`, `Finance`, `AI & ML`, `Video Editor`, `Student`, `Working Pro`, `Parent / Home`, `Elder / Senior`), Flexible Schedule Style, Hands-Free Mode, Gym target, Monthly Savings goal, and first Family contact — persisted to `public.user_onboarding_profiles` and restored automatically across app restarts.
3. **Zero Developer Jargon — 4 Clean Consumer Tabs + Detached Mic Wake FAB**:
   - **`Goldy` (Home)**: Living breathing voice orb, `"Ask Goldy"` natural chat bar, slim `2.5dp` hands-free screen overlay toggle (with hard `PAYMENT_GUARD_STOP` before UPI/Pay/OTP), camera scanner, and curated Hands-Free Helpers.
   - **`Life` (5 Practical Growth Hubs)**:
     - *Books*: Reading shelf with progress bars, key takeaways, reading reminders, and spoken hard-word/sentence explainer.
     - *Gym*: **Flexible & Forgiving** fitness tracker (*missed a day? zero guilt, zero broken streak*), adaptive workout builder, and **Upcoming Events & Time Manager** (matches, exams, weddings, shifts).
     - *Save*: Impulse stopper, **"Before You Buy — Ask Goldy"**, online platform discount/fee check (Amazon, Flipkart, Myntra, Blinkit/Zepto, Swiggy/Zomato) vs **Local Offline Market advice**, and **Price-Drop & Offer Reminders** (`₹` formatted).
     - *Skills*: Direct **free clickable course links** (`Video Editing`, `AI & Machine Learning`, `Coding & Apps`, `Finance & Markets`, `Law & Argumentation`) + study reminders.
     - *Focus*: Focus timer + screen-time saved counter, Everyday Work List, and **Role-Model "What Should I Do Next?"** mentor.
   - **`Family`**: 1-tap phone calling (`ACTION_DIAL` / `tel:`), 1-tap WhatsApp launch (`wa.me`), mother-tongue **Scheduled WhatsApp & Voice Greetings**, and Busy Hands Call Assistant with OTP scam shield.
   - **`Post`**: **Buffer-style multi-platform content queue** (`LinkedIn`, `X`, `Instagram`, `YouTube Shorts`) with `Queue`, `Ideas`, and `Sent` tabs, AI polishing, and 1-tap Publish Now.

## 11-Product Sarvam AI Integration (Invisible to Users)
| # | Sarvam Product | Model / Endpoint | Consumer Role |
|---|----------------|------------------|---------------|
| 1 | **Sarvam Prism** | `POST /v2/systemone` | Silent routing, impulse-buy risk scoring, and payment/OTP safety gates |
| 2 | **Sarvam 105B** | `POST /v2/chat/completions` | Personalized assistant replies, gym plans, offline-vs-online advice, greetings, posts |
| 3 | **Token Factory** | `POST /v2/chat/completions` | Camera vision (`gemma4`) and multi-model edge routing |
| 4 | **Saaras v4 STT** | `POST /speech-to-text` | Multilingual voice understanding across 23 languages |
| 5 | **Bulbul TTS** | `POST /text-to-speech` | Warm spoken replies & voice greetings (`bulbul:v4-flash` / `bulbul:v3` fallback) |
| 6 | **Dictate** | `POST /v2/dictate` | Clean spoken notes (`or-IN` Odia map) |
| 7 | **Mayura / Translate** | `POST /translate`, `/text-lid` | Caller language auto-detection & mother-tongue translation |
| 8 | **Document AI** | `POST /doc-ai/v1/job/parse` | PDF books, labels, medicine strips, and bills |
| 9 | **Voice Agents** | Conversational loop + `pg_cron` | Busy call relay & scheduled IST reminders |
| 10 | **Content Studio** | `/voices/clone`, `/dubbing/jobs` | Family audio postcards & regional voice content |
| 11 | **Cowork** | `POST /v2/responses` | Step-by-step task breakdown & goal next actions |

## Physical Hardware Verification
- **Device**: Samsung Galaxy A23 (`SM_A235F`, Android 14 / SDK 34, `RZ8T50YNPMF`)
- **Build**: `v3.0.0` signed V2/V3 release APK, **10/10 KMP unit tests passing**, **`0` crashes** in `AndroidRuntime:E`.
- **2-Pass Visual QA**: Verified Sign-In, Google Account Sheet, Onboarding Steps 1–3, Goldy Home, Gym, Save Money, Skills, Focus, Books, Family, and Post Buffer Queue — plus Pass 2 polish fixes (richer bottom dock scrim, Indian `₹` formatting, notched dock spacing, single-line Family subtitles) and live cold-restart session persistence.

## Build & Test
```bash
./gradlew :shared:testDebugUnitTest --no-daemon
./gradlew :androidApp:assembleRelease --no-daemon
```
