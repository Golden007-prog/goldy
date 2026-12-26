# Goldy 5.2.1 and 5.2.2 • Android builds 12 and 13

[Android download](https://goldenskaraoke.in/downloads/goldy-5.2.2.apk) · [File checksum](https://goldenskaraoke.in/downloads/goldy-5.2.2.sha256)

## Correct answers to device questions

“What time it is” missed an exact match and fell through to a model that could not read the clock. ClockQuestions now checks the entire request before general command parsing. A match reads the system instant in the current device time zone. It requires no screenshot, account profile or network call. Speech transcription can still require a connection. Asking about a supported city uses that city's time zone. Timers, settings and messages containing time questions stay separate.

Android uses a shared answer path for typed, microphone and hands-free questions. Listen replays local answers with an installed device voice. Longer answers can be spoken, and Stop cancels pending speech. A question asking how a phone feature works should no longer change a setting merely because it mentions the feature.

## Conversation and language

The new app sends no account profile or background screen with routine general questions. Explicit screen explanations may use visible text after filtering. The reading tool uses the supplied sentence. It asks for a sentence if one is missing. For short answers the server speaks the displayed answer. Longer responses may include a spoken summary. Auto selects a reply language based on the question, including common Hinglish phrases. An explicit request for a language takes precedence.

One eligible general question and answer can be used in memory to handle a related follow-up for two minutes. The app excludes sensitive content and screen requests from this context. Done, account changes and Stop clear the conversation. The service does not have live browsing or shopping data.

## Checks

The deployed router is version 9. The updated assistant and reading branches were merged into the prior live source. All unrelated production branches were preserved. The production candidate passed 44 router tests. The full local Deno run included those tests and passed 101 cases, with no failures or timeouts.

Six live, synthetic general questions exercised answers in English, Hinglish and Bengali, prior-turn context, a missing camera view and unavailable current prices. The example study plan allocated all twenty minutes, the Hinglish example stayed in Hinglish and the follow-up used the previous inertia explanation. These are spot checks, not an accuracy benchmark.


### Android release evidence

The signed 5.2.1 APK passed v2 and v3 signature checks against the App Links certificate. The build output, A23 base APK, website download and checksum all matched SHA-256 `92e43f845a681f228ffc825501616736b5f430dd98e747412a312cbd4f3ba820`. The homepage, APK and checksum each returned HTTP 200. The release passed 690 shared JVM tests and 8 Android unit tests with zero failures, skips or timeouts.

On 26 December 2026, the A23 returned “It’s 7:34 AM.” for both “What time it is” and “Hey Goldy what time it is”. “Abhi time kya hai” returned “Abhi 7:34 AM hai.” The device clock read 7:34 AM immediately before and after each submission. These checks used typed requests through the same command router that receives transcriptions. The device’s floating accessibility shortcut overlapped Send with the keyboard open. It was left unchanged. No user speech was recorded for this test. No Goldy crash entries were found in the retained log. An iOS build and spoken end-to-end verification remain pending.

### 5.2.2 local speech follow-up

The first Samsung TTS check established an engine connection without a corresponding playback event. Build 13 improved ISO language matching and the regional and embedded voice fallback. Android logged playback start and completion at 07:40:56–07:40:58 through Samsung TTS. Its player started and stopped at 24 kHz. The answer “It’s 7:40 AM.” matched the phone clock for “What time it is”. This tests the typed request, local clock and Listen control. It does not establish end-to-end microphone accuracy.

The final signed APK, A23 base APK, public download and checksum all matched `f48fda660693cebac9d4ced4fa0b16b6be4c8465487f94a8e0a5198c7e2149e5`. All 690 shared and eight Android tests passed again. Voice listening was paused before the upgrade and remained paused.
