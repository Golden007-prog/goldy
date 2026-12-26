# Goldy 5.4.0 • Android build 15

[Android download](https://goldenskaraoke.in/downloads/goldy-5.4.0.apk) · [SHA-256](https://goldenskaraoke.in/downloads/goldy-5.4.0.sha256) · [Release site](https://goldenskaraoke.in/)

## Quick start

1. **Voice → My voice** offers a local recheck if a previous enrollment reading is available. A mismatched or missing reading requires a fresh recording. Cloning remains a separate choice.
2. **Voice → Hands-free** lets you teach “Hey Goldy” and “Goldy stop”. For shared rooms, turn on **Wake first**, choose **Start listening** and wait for the chime before each request. Default mode can send matching speech online before wake confirmation. In Wake first, waiting audio stays local. A command after the chime, dictation or a camera follow-up still needs the full speaker check and can be transcribed online.
3. **Goals → Coach** lets you choose an activity and **Plan a week**. Pick a strategy and adjust the steps. Tracker changes and reminders start off. **Personalise with AI** opens the description for review before submission. Onboarding also offers a shortcut past manual goal settings.
4. **Draft with AI** lets you change the format. If your session has expired, sign in with the same account to return to that selection. You can also write and edit a draft on the phone. No automatic send, contact lookup or publishing.
5. In **Voice → Tools**, choose **App shortcuts → Study library** or ask “Find a video on photosynthesis”. Review the destination before opening it. **Important alerts** only checks eligible public alerts from selected apps. Say “Read my important updates” for counts, app labels and reasons. **Snapchat streaks** uses your own check-ins and has three card designs. The nickname is hidden by default. A shared card is served from memory for up to five minutes. The destination app may retain a copy.
6. **Open camera** targets Samsung Camera where available. Opt-in camera questions use one scoped live preview per question on a supported, unlocked phone. No continuous video or automatic shutter. Snapchat photo and save requests have their own foreground checks. You still choose the recipients.

## Coverage and measurements

| Area | What was checked |
|---|---|
| Seven goals | 60 activities per goal × 10 weekly strategies give 600 plans per goal. All 4,200 have distinct task sets after discarding labels, calendar dates, order and punctuation. Checks cover 18,060 active steps and 4,200 valid AI description requests. |
| Sarvam drafts | 70 goal-specific formats give 4,200 distinct routine and document requests. Tested input, editor storage, spoken selection and server mapping. Server tests used simulated provider responses. Live generation was sampled directly through Sarvam MCP in English, Hindi and Bengali, separately from the signed-in app. |
| Study library | 840 topics in 42 subjects. 46 possible actions filtered for suitability produced 13,841 distinct searches and 6,720 editable handoffs. These 20,561 previews depend on installed apps or web destinations. External results and delivery were not exhaustively tested. |
| Local speech | Six synthetic speech clips went through Sarvam transcription, including mixed Hindi and English. Tests cover the resulting requests. Nine more Indic clock replies use local phone time, with phrasing checked using Sarvam translation. No network time lookup. |
| Existing review archive | Revalidated the prior 1,056 records across 33 waves. The archive records 6 failed attempts and 0 timeouts. Those reviews predate this update. |

The counts above describe compatible parameter combinations and stay separate from the existing 524,288 calculator inputs and shortcut aliases.

## Speaker evaluation on the Galaxy A23

An isolated instrumentation package used 60 synthetic WAV files across 12 voice settings. The first eight were previously used for calibration. The four new settings were held out from threshold tuning. No owner recording was used. The instrumented build used the same speaker gate as the release. The results below count accepted requests. Other speakers and mixed speech should be rejected.

| Case | All voices | Cases involving new voices |
|---|---:|---:|
| Matching speaker | 27 / 36 | 9 / 12 |
| Other speaker | 1 / 396 | 1 / 228 |
| Speaker switched mid-clip | 0 / 132 | 0 / 76 |
| Equal-volume overlap | 0 / 12 | 0 / 4 |
| Quieter second speaker | 4 / 12 | 1 / 4 |
| Matching voice plus noise | 8 / 12 | 3 / 4 |

All 12 enrollments completed. No skipped cases or execution errors. Warm local matching on the 36 same-speaker clips took 203 ms at the median and 781 ms at the 95th percentile, including early rejections. The median for the 29 requiring model inference was 223 ms. Cold model initialization took about one second. These timings exclude recording, transcription, generation and playback.

A separate desktop experiment with an extra overlap detector completed 840 synthetic trials. It reduced accepted overlaps from 106 to 66 of 392, but rejected three extra owner clips. That detector is excluded from the release. Similar speakers, background audio, quiet speech and room acoustics remain open issues. A true home test requires the owner and consenting nearby speakers. There is no head-to-head speed result against another assistant.

## Verification

- Cached Gradle 8.12 completed the signed Android release with 869 shared and 45 Android tests passing, zero failed, skipped or timed out. Seven Deno suites passed 176 tests, zero failed or timed out. The JVM Omni search test averaged 6,522 ns over 1,000 queries. The [run log](CODEX_MORNING_ITERATION_LOG.md) includes the earlier blocked builds.
- Production `goal-companion` v4 was read back after deployment. All three bundled files matched the tested source after import path normalization. The previous v3 deployment matched the repository before deployment. The router, media worker and existing Google configuration were left in place.
- Android build 15 is 60,366,838 bytes. Its SHA-256 is `a0fde54cdc80cdfcb6b204fac69349a70855459b901d11b877048a3cd448d25e`. The packaging check verified Android signatures v2 and v3 against the App Links certificate and found no test audio in the release.
- The installed A23 package, local build, public checksum and freshly downloaded APK matched. The homepage and APK both responded with HTTP 200. Vercel deployment `dpl_9pTaPJs4UsrmLmqHLDjkV8oRR6kg` served the domain at verification time.
- Reviewed 27 A23 screen captures across two build revisions, 17 on the published APK, including repeated checkpoints. Black and white weekly previews, AI description, study setup, voice controls, app shortcuts, login recovery and the local editor were inspected. The user’s exact typed question “What time it is” returned 5:04 AM while the phone showed 5:04. Retained AndroidRuntime error lines at the final check numbered zero. The system's floating accessibility shortcut covers some right-edge content. The main Voice switches were inset and support tapping the whole row.
- The A23's prior session required sign-in. Verified the sign-in button, cancellation and offline editor. A successful authenticated generation, live owner speech, real notifications, Snapchat capture or sharing, camera scene answers, iOS runtime, frame rates and a full screen-by-screen regression sweep remain unverified in this release. The phone was left at **My voice**, paused. No voice enrollment or access settings were changed.
