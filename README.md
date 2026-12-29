# Goldy · Rust workspace

[Download the current signed Android app and check its file integrity](https://goldenskaraoke.in/#install) · [Website](https://goldenskaraoke.in)

This branch contains the Rust migration of Goldy 5.6.0. Run the native Rust app, CLI or server from the repository root. See the [Rust setup and architecture](docs/RUST.md), [review checkpoint](docs/RUST_PROGRESS.md) and [Rust service contracts](docs/RUST_SERVICES.md).

```bash
cargo test --workspace --locked
cargo run --locked -p goldy-app
cargo run --locked -p goldy-cli -- practice
cargo run --locked -p goldy-server
```

## Goldy 5.6.0 build 18

[Choose a build and check sign-in](docs/GOLDY_5_6.md). Goldy Rust has a Google-connected Android build and a separate offline preview. Open **Voice → Start practice → Explore tasks**. The 62,370 scenarios use pairs from 840 topics and 420 routines. Try `cargo run --locked -p goldy-cli -- task 1`. See [the provider checklist](supabase/GOOGLE_LOGIN.md).

The Rust app supports Linux and Android NativeActivity with an optional local microphone check. The full Android target uses the Rust library for local voice processing, speaker checks, command preflight, stateless answers and cursor decisions. The iOS target has a Rust static library bridge. Existing Kotlin/Compose and Swift platform surfaces, Supabase provider functions, database migrations and the hosted installer remain in this repository. Conversion of every screen, system integration and deployed function to Rust is incomplete. The public installer still serves the last signed release.

## Existing mobile host

Goldy is a native Kotlin Multiplatform phone assistant. **Home** is for asking questions, **Goals** opens seven daily activities, and **Voice** handles setup, permissions and tools. Goldy runs on Android 8 or later. Check the separate macOS workflow for unsigned device and simulator results.

## Native features brought forward from build 17

The download above serves the last signed release. These changes are in the candidate.

- **Voice → Cursor → Start practice** opens a local exercise. Try “Point to Search”, “The second one”, “No, the one above” and “Tap it”. You can use the buttons or type. No microphone or permission to read other apps is needed for practice.
- Turn on Cursor for your account to point inside Goldy. Guide is the default. Enable Direct for each supported app only when you want to activate a verified control. “I’ll take over” clears the pointer. “Goldy stop” also pauses listening. See [supported commands and Android restrictions](docs/GOLDY_ANDROID_CURSOR.md).
- **Voice → My voice → Test my voice** or **Test “Hey Goldy”** explains how to retry. The [private check](docs/GOLDY_COACH.md) pauses listening, runs entirely on the phone and discards its sample. Start hands-free listening again yourself when ready.
- Command verification checks each speech window and rejects interrupted or stale requests. Try “Explain gravity in Bengali” followed by “Another example”. The language of a short follow-up can now use the previous eligible answer.
- [Cloud verification and current limitations](docs/CODEX_CLOUD_PROGRESS.md) · [Release process](docs/GOLDY_RELEASE.md)

## Getting started

1. Sign in and open **Voice → My voice**. Read the sample yourself. If **Use my saved reading** appears after an upgrade, you may ask Goldy to check your existing enrollment locally. If that fails, record a new passage. Online cloning is a separate option.
2. After enrollment, try **Test my voice**. This local check sends no audio and runs no commands. In **Hands-free**, leave **Overlapping voices** on to skip suspected mixed speech. Reflections and noise can make Goldy ask again. Choose **Start listening** when ready. Allow the microphone and overlay for background listening. Screen control, contacts, notifications, camera and call access are separate choices.
3. Say “Hey Goldy”, then your request. Say “Goldy stop” to pause listening and replies. Matching is local and imperfect. Choose Longer pauses to wait up to 15 seconds after the chime. Two short samples can enable local recognition of your isolated wake phrase. Default listening can send matching speech online before it recognises a wake phrase. In shared rooms, teach both “Hey Goldy” and “Goldy stop”, enable **Wake first**, start listening and wait for the chime before each question. Follow-ups, dictation and approved camera questions can go online. After teaching the phrase, **My voice → Test “Hey Goldy”** checks it without opening a listening turn.
4. Open **Goals → Set up a goal with AI**. Speak or type one sentence, or use a starter plan. Edit the suggested week before saving. You choose whether to change tracker targets and schedule alerts. Open **Goals → Routines** to schedule one of 420 activities. The calendar supports 846,720 weekday and five-minute time combinations.
5. In **Goals → Coach**, pick an activity. Choose **Plan a week** for ten editable offline strategies. For a ready-to-edit description, choose **Personalise with AI**. Try **Draft with AI**, **Talk it through** or **Guided practice**. Each of the seven goals has 60 activities. Their 20 local tools give 8,400 combinations, 10 practice formats give 4,200 and two companion modes give 840. Rehearsal uses fictional examples. A separate set of 70 goal-specific document formats gives 4,200 AI draft options. The 4,200 weekly plans use local activities and schedules. Drafts stay on this phone only when you ask to keep them.
6. **Open camera** uses the normal camera app. For questions on a compatible Samsung phone, open **Voice → Camera**, opt into Samsung Camera questions and allow Goldy in Accessibility. Ask “Hey Goldy, what do you see?” with Camera open. This shares a centre crop of that live window per question. Goldy saves no photo. For other devices or blocked windows, try **Live view** and review the on-screen sharing choices.

7. Open **Voice → Tools** for **App shortcuts**, **Snapchat streaks** or **Important alerts**. Choose apps and save rules before allowing notification access. Only eligible public alerts are checked on the phone. High-priority matches get a dot on Home. Streak reminders use a private list you maintain. After a daily check-in, design a card and preview it before choosing where to share it. Goldy does not send snaps or read Snapchat friends.
8. In **App shortcuts → Study library**, pick a topic or say “Hey Goldy, find a video on photosynthesis”. The catalog covers 840 topics and 20,561 applicable previews. Each search or draft waits for your review.

The [5.4.1 verification record](docs/GOLDY_5_4_1_RELEASE.md) covers the installed build, live download, test results and platform limits. Run `tools/prepare-goldy-release.ps1` after the signed build to populate the APK download before deploying the portal.

## Try it

| Say or type | Result |
| --- | --- |
| “What time it is?” | Uses the clock and time zone on the phone. Try “Time batao” or “এখন কটা বাজে?” too. |
| “Explain inertia”, then “Give me an example” | Uses the last eligible answer for a short follow-up. Done clears that context. |
| “Log 1 glass of water” | Adds one glass to today's local count. “How much water today” reads it back. |
| “Compare online 500 plus delivery 40 versus local 520” | Compares supplied amounts offline. The shop saves ₹20. |
| “Skipped coffee 250” | Adds ₹250 to this month's savings. |
| “Read 15 pages” | Advances the current book or starts a reading log. |
| “Add task buy groceries” | Adds a Focus task. “Mark task done” completes the first open item. |
| “Missed gym today” | Preserves the next workout and the current week's progress. |
| “Switch to white mode and open Books” | Validates both actions, switches theme and opens the reading shelf. |
| “EMI for 5 lakh at 9% for 5 years” | Estimates the monthly instalment, interest and total repayment. |
| “Extract GST from 1180 at 18%” | Separates ₹180 included tax from the ₹1,000 base. |
| “Finish 100 pages at 25 pages per day” | Calculates four reading days without changing the reading log. |
| “Open phrasebook” | Opens local travel phrases in 12 Indian languages. |

Typed commands and transcribed speech use the same local router. Cloud speech recognition, voice cloning and camera explanations can require a network connection. The Home camera opens the phone’s normal camera. Opening it alone does not transmit an image. Android phone controls require device support and permissions. On iOS, unsupported controls give manual guidance.

Goals shows reading, workouts, savings, lessons, tasks and water. Existing undated hydration and savings totals are attributed to the first signed-in account for the current day and month. Later entries are scoped by account. Android restores future reminders after a normal reboot. A force-stop can suppress delivery.

## What the catalog counts

[The local catalog](docs/GOLDY_500000_OMNI_FEATURES.md) contains **524,288 indexed inputs across 32 offline calculators**. Each calculator has 16 indexed rates and 1,024 quantities. Different inputs can give the same answer. Ordinary phone shortcuts, language aliases and custom rates are excluded. The old server registry separately counts prefix and suffix variants. It was read for comparison and left unchanged.

## Previous 5.0.0 verification

Android 5.0.0 build 8 passed 502/502 shared tests and 10,000 fuzz cases. The sign-in router passed 18/18 offline tests. All 524,288 calculator presets ran through the shared router. The audit export contains 1,056 validated reviews, 6 failed attempts and 0 timeouts. The 64 focused Gradle checks and four A23 screen reviews produced 176 inspected PNGs. Retained logs had 0 AndroidRuntime errors. Google sign-in reached onboarding on the A23 and a successful Google login was recorded by Supabase. Follow-up checks include camera previews in better lighting, frame times and iOS hardware.

### Google sign-in

The **Continue with Google** button opens Android Credential Manager. An existing user can reach it through **Profile → Switch account** and cancel without signing out. New builds use Goldy’s public web client ID. For another project, override `GCP_WEB_CLIENT_ID` in the build environment and match the router setting. Register the Android package and release certificate with Google, configure the Supabase callback, and keep the secret in the provider dashboard. [Android integration](https://developer.android.com/identity/sign-in/credential-manager-siwg-implementation) · [Supabase configuration](https://supabase.com/docs/guides/auth/social-login/auth-google)

Manual email sign-in requires the code in the [Supabase email template](https://supabase.com/docs/guides/auth/auth-email-passwordless). The iOS target uses email confirmation until a native Google callback is supplied.

See [the morning log](docs/CODEX_MORNING_ITERATION_LOG.md) for the build history, [the audit report](docs/SUBAGENT_1000_AUDIT_REPORT.md) for failed attempts and limitations, and [the JSONL export](docs/subagent_shards_v5.jsonl) for the findings.

## Build and test

On Linux follow the [Cloud guide](docs/GOLDY_CLOUD.md). Start with these commands from a clean checkout.

```bash
bash tools/cloud-setup.sh
bash tools/cloud-verify.sh
```

For an unsigned candidate use `:androidApp:assemblePreview`. A missing production key fails the release build. There is no debug signing fallback.

Use the cached Gradle 8.12 executable on the Windows workstation. Supply signing configuration locally and never stage signing keys or environment files.

```powershell
& 'C:\Users\oikan\.gradle\wrapper\dists\gradle-8.12-all\ejduaidbjup3bmmkhw3rie4zb\gradle-8.12\bin\gradle.bat' :shared:testDebugUnitTest :androidApp:assembleRelease --no-daemon
python -B tools/verify_goldy_audits.py
```

iOS requires macOS and Xcode. The Windows shared tests exercise the Android JVM target.

## Earlier milestones

The following historical notes describe previous releases and their original checks.

## What's New in v4.2.0 (Fixed Voice Clone, `232` Language/Dialect Picker, `260` Voices & Bulletproof `"Hey Goldy"`)
- **Fixed `"Hey Goldy"` Wake Reliability (`GoldyTouchlessVoiceEngine` v4 + `VoiceIdentityVerifier` v2 + `media-doc-worker` v4)**:
  - **No more permanent lockout**: Saying `"Goldy stop"` now pauses active speech/calls **without** disabling Always Listen (`"stop listening"` explicitly turns Always Listen off). Turning **Hands-Free Screen Mode** ON also re-arms listening (`always_listen_v43`).
  - **Strict Selected-Language Listening**: `saaras_transcribe` locks to your chosen language (`strictLanguage = true`) instead of randomly guessing scripts on short wake clips.
  - **Echo Cooldown & Auto-Heal**: Removed bare-wake `"Yes, I'm listening."` TTS self-echo, added a `420ms` post-playback/ACK guard, auto-reconnects `AudioRecord` if Android interrupts capture, and strips conversational filler prefixes (`"Yes, I'm listening. Can you open YouTube?"` → opens YouTube).
  - **Voice Lock Optional by Default**: Recording a voice clone no longer silently forces `Recognize Only My Voice` ON (`owner_only_lock_v42` defaults `false`, spectral mean-centered `0.58f` similarity when enabled).
- **Fixed Voice Clone Studio (`media-doc-worker` v4 + `skydive-router` v5)**:
  - Dedicated **12-language Clone Picker** (`English`, `বাংলা`, `हिन्दी`, `தமிழ்`, `తెలుగు`, `मराठी`, `ગુજરાતી`, `ಕನ್ನಡ`, `മലയാളം`, `ਪੰਜਾਬੀ`, `ଓଡ଼ିଆ`, `অসমীয়া`) with native-script 12s reading scripts & preview sentences (zero hardcoded Hindi for non-Hindi users).
  - File-backed `owner_ref_voice.b64` storage (up to 3 MB, passed to `/voices/clone` with `remove_background_noise: true` whenever no permanent `svc-` ID is present), auto-evict old `Goldy*` voices on HTTP 403 org cap, custom text-to-speak box, **`0.85x / 1.0x / 1.15x`** speed pills, and **`Use My Cloned Voice for Replies`** toggle.
- **`232` Particular Languages, Regional Dialects & Global Accents (`LanguageAndVoiceCatalog.kt`)**:
  - Searchable picker (`All (232)` · `Indian (23)` · `Dialects (134)` · `Global (75)`) including Hinglish, Banglish, Tanglish, Tenglish, Bhojpuri, Marwari, Haryanvi, Sambalpuri, Sylheti, Kolkata/North Bengal Bengali, US/UK/AU/SG English, Spanish, French, German, Arabic, Japanese, Korean, and more — plus **`Lock "Hey Goldy" & Mic to Selected`**.
- **`260` Selectable Voice & Speaking Options**:
  - `My Cloned Voice` + **`222`** verified `bulbul:v4-flash` persona voices + **`37`** verified `bulbul:v3` studio voices, formatted with clean human names, searchable & filterable by language/style, with one-tap **`Play`** preview and **`Use`** selection applied across Home, Voice, Overlay, and Call Autopilot.

## Physical Hardware Verification (v4.2.0)
- **Device**: Samsung Galaxy A23 (`SM_A235F`, Android 14 / SDK 34, `RZ8T50YNPMF`)
- **Build**: Signed V2/V3 release APK (`versionCode = 7`, `versionName = "4.2.0"`), **13/13 KMP unit tests passing**, **`0` `AndroidRuntime:E` crashes**.
- **Edge Function Smoke Probes (`media-doc-worker` v4 & `skydive-router` v5)**: Verified `arnab_bn_conversation` persona (`470 KB` b64), `strictLanguage` STT (`en-IN-us` → `en-IN`, `"Hey Goldy."`), `adhoc_ref_audio` live clone fallback (`usedClonedVoice: true`, `179 KB` b64), and Bengali `create_voice_clone` (`HTTP 201`, `usedClonedVoice: true`, `445 KB` b64 preview).
- **Live Device QA (`RZ8T50YNPMF`)**: `SkydiveOverlayService` auto-started `isForeground=true` (`types=40000080`), single steady `AudioRecord` (`source=1`, `locale=en-IN strict=true`), **`GoldyNotificationListenerService` active**, live wake heard `"Open YouTube for me."` and `"Hey Goldy."` + follow-up utterance cleanly with zero self-echo or random script drift.

## What's New in v4.1.0 (`92,160` Instant Basic Actions + `"Hey Goldy"` Wake & Voice Typing Fix)
- **Bulletproof `"Hey Goldy"` Always-On Listening (`GoldyTouchlessVoiceEngine` v3 + `SkydiveOverlayService`)**:
  - Uses `MediaRecorder.AudioSource.MIC` (full AGC gain on Samsung Galaxy A23) with `VOICE_RECOGNITION` fallback, tuned adaptive RMS threshold (`max(noiseFloor * 2.1, 250.0)`), 600ms pre-roll, single-slot `pendingWav` queue, and deadlock-free `stopWorkerAndRelease()`.
  - Runs as `microphone | specialUse` foreground service (`types=40000080`) on Android 14+ so `"Hey Goldy"` stays live even while YouTube, Kindle, or other apps are in the foreground (`always_listen_v42` enabled by default).
  - Phonetic & Indic native-script `WakeWordMatcher` (`"Hey Goldie"`, `"Goldi"`, `"गोल्डी"`, `"গোল্ডি"`, Tamil, Telugu, Kannada, Malayalam, Gujarati, Punjabi, Odia) + instant ACK chime & crisp local TTS reply.
- **`92,160` Instant Basic Phone Actions (`BasicActions90kEngine` + Supabase `007_basic_90k_actions.sql`)**:
  - Exported to [`docs/GOLDY_90000_BASIC_ACTIONS.md`](docs/GOLDY_90000_BASIC_ACTIONS.md) (`18` families × `10` clusters × `512` = **`92,160`** actions) and seeded into Supabase `public.basic_voice_action_clusters` (`180` clusters, `92,160` total actions).
  - Combined with `41,577` touchless life scenarios (`Touchless40kRegistry`) = **`133,737` total touchless capabilities** searchable right inside the **Voice** tab with one-tap **`Try It`** buttons.
  - **`media-doc-worker` v3**: Expanded `saaras:v4` basic-action keyterms (`"Hey Goldy"`, `"open YouTube for me"`, `"type for me"`, `"press enter"`, `"scroll down"`, `"flashlight on"`, `"set alarm"`, etc.).
- **3-Tier App Launcher & Polite Wrapper Normalizer (`PhoneVoiceController` v2)**:
  - Strips `"can you"`, `"could you"`, `"please"`, `"for me"`, `"right now"`, `"mere liye"` so `"Hey Goldy, open YouTube for me"` opens YouTube (`com.google.android.youtube` + fuzzy launcher label + web fallback) in `<5ms` locally.
  - Covers YouTube search/play/shorts, Amazon/Flipkart/Spotify/Play Store search, Google Maps navigation, contact calls & speakerphone, WhatsApp/SMS drafts, alarms & countdown timers, reminders/notes/calendar, global keys, scrolling/reels, volume & media keys, flashlight/selfie/video camera, quick settings panels, battery/time/date/network readouts, and `PAYMENT_GUARD_STOP` safety.
- **Hands-Free Voice Typing & Field Editing (`SankalpAccessibilityService` v2)**:
  - Say *"type for me Hello from Goldy"* or tap **`Type For Me Now (15s)`** to type directly into any focused or visible text box (`ACTION_SET_TEXT` + clipboard fallback + API 30+ `ACTION_IME_ENTER`), plus `clear`, `delete last word`, `select all`, `copy`, `cut`, `paste`, `press enter`, and `hide keyboard`. Refuses password, PIN, CVV, and OTP fields.
- **Live Home & Voice Hub Sync**:
  - Home Ask bar routes typed phrases through `executeLocalVoiceCommand` first, syncs live `Hands-Free: On` status, and uses a crisp 1-line placeholder.
  - **Voice** tab features the live **`"Hey Goldy"` Status Card** (`Listening` / `Armed`, last heard phrase, last action summary), Quick Action Chips (`Open YouTube for me`, `Type: Hello!`, `Battery %`, `Current Time`, `Wi-Fi Panel`, `Scroll Down`), and `133,700+ Voice Actions` explorer.

## Physical Hardware Verification (v4.1.0)
- **Device**: Samsung Galaxy A23 (`SM_A235F`, Android 14 / SDK 34, `RZ8T50YNPMF`)
- **Build**: Signed V2/V3 release APK (`versionCode = 6`, `versionName = "4.1.0"`), **12/12 KMP unit tests passing**, **`0` `AndroidRuntime:E` crashes**, **`0` monitor contention warnings**.
- **Cloud STT Verification (`media-doc-worker` v3, Bulbul -> Saaras v4)**: `ALL_PASSED` (`'Hey Goldy!'`, `'Hey, Goldy, open YouTube for me.'`, `'Hey Goldy, type for me, Hello from Goldy.'`).
- **Live Device QA (`RZ8T50YNPMF`)**:
  - `SkydiveOverlayService` auto-started `isForeground=true` with `types=40000080` (`specialUse | microphone`) and **1 single steady `AudioRecord` (`source=1`)**.
  - Live multilingual wake recognition worked across English, Bengali, Hindi, and Kannada while ignoring non-wake room chatter; overlay capsule stayed live right over YouTube.
  - **`"Open YouTube for me"`** opened `com.google.android.youtube` into foreground with **0 `AudioRecord` closes**.
  - **`"Type: Hello!"`** cleanly copied `"Hello from Goldy!"` to clipboard with prompt to enable Touchless Screen Control (Accessibility is toggled off by Android 14 Restricted Settings on the phone).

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
