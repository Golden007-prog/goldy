# Goldy 5.2.0 • Android build 11

[Signed Android installer](https://goldenskaraoke.in/downloads/goldy-5.2.0.apk) · [SHA-256](https://goldenskaraoke.in/downloads/goldy-5.2.0.sha256) · [Website](https://goldenskaraoke.in)

## What to try on Android

- **Voice → Hands-free** lets you choose Auto for mixed-language speech, enable Longer pauses, and start or stop listening. With voice matching set up, record “Hey Goldy” twice to enable an optional local wake pattern. Say the wake phrase on its own and wait for the chime, or include the whole request. “Goldy stop” pauses the listener and cancels replies.
- **Goals → Coach** opens a searchable list. For example, say “Quiz me to read one chapter” or “Make a checklist to learn video editing.” A typed or spoken match requests an online guide. Browsing tools stays local until you ask. The guide uses the built-in activity and tool instructions, language and voice choices. It does not include your written responses, screen or clone reference recording. Generated guidance never becomes a phone command.
- Say **“Open camera”** for the stock camera app. Goldy does not press the shutter. On the Samsung A23, opt into **Voice → Camera → Samsung Camera questions** and allow Accessibility. With Camera open, point at an ordinary object and ask **“Hey Goldy, what do you see?”** Keep private information, documents, people and screens outside the view.
- A camera question uses Android 14’s [window screenshot API](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#takeScreenshotOfWindow(int,java.util.concurrent.Executor,android.accessibilityservice.AccessibilityService.TakeScreenshotCallback)) to read the live viewfinder once. The app checks the active Samsung Camera window, specific preview controls, account, lock state and permission, then sends the centre crop and question to the cloud. No photo file, gallery entry or continuous video stream is created. This is a view at the time of a request. It cannot infer events between requests. Protected or unrecognised previews may be unavailable.
- **Live view** uses an in-app camera preview when the phone camera cannot share its window. Choose Explain once or allow questions until you leave that view. Book pages require a separate review each time. See [document retention](https://docs.sarvam.ai/doc-ai/resources/data-retention).
- If an older installation asks you to sign in again, use **Profile → Switch account** and choose the same account. Earlier builds discarded refresh credentials. New Android sign-ins protect the refresh token with Android Keystore.

## Coverage and limits

The 4,200 combinations are 210 existing activities paired with 20 new interactive tools. Each has a distinct local route, spoken trigger and cloud guide input. The catalog test enumerates all of these through the production shared dispatch path and checks privacy and uniqueness. It does not make 4,200 paid requests. Reminders, calculator presets and aliases are separate counts. The tools include a checklist, walkthrough, quick start, stopwatch, intervals, tally, weekly tracker, progress, deadline, pace, budget, decision, habit cue, fallback plan, recall test, teach-back exercise, draft, reflection, next task and spaced review dates.

| Area | Implementation and limits |
| --- | --- |
| Understanding | The assistant starts Prism routing and 105B generation together. It validates both results before returning a reply. The speech step has its own deadline. [Token Factory](https://docs.sarvam.ai/api/token-factory) · [Decisions API](https://docs.sarvam.ai/api/token-factory/decisions-api) |
| Speech | Saaras handles mixed speech, Dictate handles user-requested text and Bulbul produces voice replies where supported. The owner filter precedes transcription. Audio verification is fallible. Local wake matching alone cannot execute a command. |
| Language and vision | Translation and pronunciation use Mayura or Sarvam Translate. Camera questions use the hosted Gemma vision model. Document AI handles approved book pages. A short audio reply depends on language and service availability. |
| Voice and planning | Content Studio voice cloning remains optional. The planner uses a 105B task-planning workflow. A standalone hosted Cowork agent was not provisioned. |
| Voice Agents | The [practice relay](../supabase/functions/voice-practice/README.md) and Android client have offline coverage. No committed agent or workspace credentials were provisioned. Practice stays hidden while unavailable. No live SIM or WhatsApp audio bridge was established. |

The Android overlay uses one steady recorder and the existing 420 ms echo guard. The voice matcher was exercised with synthetic audio. In 119 held-out clips, it accepted four isolated wake samples and rejected 115 other phrases. These samples do not establish real-world accuracy. The same-host JVM harness saw voiceprint extraction drop from 9.17 ms to 5.32 ms in an early candidate. Intent dispatch increased from 31.31 µs to 32.43 µs. The tests do not compare end-to-end speed with other assistants.

## Verification

The 26 December run passed 673 shared tests, 8 Android camera tests and 86 Deno tests with zero failures or timeouts. Shared coverage includes 10,000 fuzz inputs and the Coach enumeration. The live router and media worker were updated to version 8 and read back byte-for-byte. A missing account token returned HTTP 401 on the camera endpoint. A Bengali guide with replay controls appeared on the A23. The stock camera app opened and cancelled, and Android confirmed rear-camera connect and disconnect for Live view. No personal camera frame, book, call, private recording or credentials were supplied to the services for QA.

The A23 showed the system accessibility shortcut over part of the right edge of some screens. The device setting was preserved. No real voice recognition, live Samsung window answer, credential rotation, or iOS device run was verified. The iOS version metadata was advanced to 5.2.0 build 11. Camera window sharing and the local wake template are Android features.


### Hardware and publication

Android release 11 was signed with the App Links certificate and verified with APK signature schemes v2 and v3. The production homepage, checksum and Android link returned HTTP 200. The installed base APK, release output, [public download](https://goldenskaraoke.in/downloads/goldy-5.2.0.apk) and public checksum all matched SHA-256 `3f784a749dfca47ae697e7f60569c2b6783c730a2afcb4b6837ee1fa853916b7`. File size was 15,592,071 bytes.

Twenty A23 screenshots across development builds and the release were inspected, including both palettes on the release. No viewfinder was saved. Goldy opened Samsung Camera and returned to the app on Back. Accessibility and Samsung Camera questions showed enabled. After the owner approved online transcription, the final Voice panel showed Listening, Your voice only and Auto. Bengali remained selected. Android reported one steady AudioRecord open, zero closes and zero recorder failures during the initial check. The microphone was not silenced. The retained AndroidRuntime log had zero Goldy crash entries at that check.

| A23 graphics sample, 15 seconds | Frames | Janky frames | 95th percentile |
| --- | ---: | ---: | ---: |
| 5.1.1 idle before changes | 1,362 | 0 | 22 ms |
| 5.2.0 initial candidate | 1,315 | 52 | 42 ms |
| Initial candidate, second sample | 819 | 41 | 46 ms |
| Released curve renderer | 1,323 | 43 | 36 ms |
| Released renderer, warm | 1,326 | 41 | 36 ms |
| Further sample including navigation towards Voice | 970 | 45 | 38 ms |

These are Android gfxinfo samples with different thermal and service states. The final warm sample had 3.09% jank, worse than the old idle sample. No zero-jank or competitor claim is supported. A controlled frame trace with matching background services remains useful. The final JVM run measured mean wake-text parsing of 2.42 µs over 12,000 inputs, basic intent parsing of 26.62 µs over 6,000 and voiceprint extraction of 5.46 ms over 60 synthetic clips. None of these measures the network or a live person's speech.
