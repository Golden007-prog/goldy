# Goldy 5.3.0 • Android build 14

[Android installer](https://goldenskaraoke.in/downloads/goldy-5.3.0.apk) · [SHA-256](https://goldenskaraoke.in/downloads/goldy-5.3.0.sha256) · [Website](https://goldenskaraoke.in)

The release APK is 60,255,138 bytes. Local, public and installed SHA-256 values matched `00f233c228a923c1a4355588bad10f417580d669050037407860e125d192fe9f`. Android signatures v2 and v3 were checked against the Android App Links certificate.

## Starting on a phone

1. Open **Voice → My voice** and read the passage in a quiet place for 12 seconds. The new check requires fresh enrollment. Recording a speaking clone is a separate choice. The app keeps the enrollment profiles locally.
2. Under **Hands-free**, choose **Set up wake phrase** and say “Hey Goldy” twice, once per recording. The default allows five seconds per sample. Extra time allows eight. If the second attempt fails, the first good sample stays in memory for your next try.
3. Choose **Start listening** only when ready. Matching speech can be sent online for transcription, including before a wake is confirmed. The optional paired wake pattern can trigger a local chime. The command still needs independent speaker verification. Use “Goldy stop” or the visible Stop control. Local matching is imperfect and is unsuitable as sole authorization for a sensitive action.
4. For goals, choose **Goals → Set up a goal with AI** and describe the change you want. Review the draft, edit individual tasks or move a missed workout to a later free day. Tracker changes and alerts only apply after you choose to save. If your old session has expired, use **Sign in again** with the same account. On-device starter plans remain available.
5. In **Goals → Coach**, choose an activity and try **Draft with AI**, **Talk it through** or **Guided practice**. The hosted voice session is optional, bounded to one minute and eight turns, with tools and call transfers disabled. Conversation practice does not pick up SIM or WhatsApp calls.
6. Under **Voice → Tools**, choose **Important alerts**, **App shortcuts** or **Snapchat streaks**. Select apps and save rules before enabling alert checks. Notification content is filtered locally. Public alert summaries expose app, reason and age. Home can show the count of high-priority matches. Private, sensitive and work-profile notifications are excluded. Goldy never presses a notification button or replies to a sender.

## What the counts mean

| Area | Verified scope |
|---|---|
| Activities | 420 distinct activities across seven goals, including 210 new ones. Existing IDs stayed stable. |
| Local Coach | 8,400 task and tool combinations. The new 30 activities per goal each use 20 existing tools, adding 600 combinations per goal. |
| Guided practice | 420 activities × 10 interactive exercise formats. 4,200 distinct request paths were exercised with simulated answers and correct and incorrect submissions. |
| Goal companion | 420 Cowork draft requests and 420 conversation requests. The hosted Voice Agent receives the selected built-in activity as context. No user contact, recording or personal draft is needed to create an example. |
| Reminders | 846,720 one-off activity, weekday and time combinations, enumerated in memory. These are separate from tools and generated exercises. |
| Notification filters | 132,360 distinct tested rules across 76 eligible catalog packages. These combine app, applicable reason, priority, freshness, sender type and button presence. Goldy found 17 compatible Android launcher packages on the A23, corresponding to 40,440 possible rules. The count depends on installed apps. It does not count distinct third-party actions. |
| App handoffs | 36 searchable shortcut entries, some overlapping existing voice commands. Availability depends on installed apps and external providers. Messaging and calendar forms require review. |

## Device results and limitations

- The final cached Gradle run executed 820 shared tests and 31 Android tests, all passing, with no errors or skips. The seven-function Deno run passed 172 tests. Unit suites include deterministic fixtures. The A23 running Android 14 returned no Goldy process crash entries in the retained sample.
- A separately signed instrumentation APK supplied 40 synthetic WAVs from eight Sarvam speech settings. The production APK contains the model, license and attribution, no test audio. The test package was removed afterwards. Speaker checks ran locally and captured no microphone audio. The observations below informed calibration, so the results cannot establish accuracy for unseen human speakers.

| Accepted by A23 | Previous filter | Shipped filter |
|---|---:|---:|
| Same synthetic voice, 24 trials | 20 | 18 |
| Different synthetic voice, 168 trials | 58 | 0 |
| Speaker changed after wake, 56 trials | 41 | 0 |

Six genuine synthetic requests were rejected. The final check uses short and long speaker profiles, chosen by duration before scoring. It checks individual voiced spans, transitions and the overall match. The earlier pitch and spectrum check still runs first. The 24 same-voice decision times averaged 254 ms and ranged from 4 to 584 ms, including early rejections. This measures the test clip read and local verification only. No end-to-end speed advantage over Google or Bixby was established.

- The [wake and capture checks](GOLDY_WAKE_53.md) cover synthetic audio only. Three generated English, Hindi and Bengali clips were reused across ten timing and noise conditions. The new capture policy retained a single complete clip in 30/30 cases, compared with 9/30 using the prior framing.
- The physical checks included the seven-goal list, starter plan review, same-account sign-in prompt, draft and practice entry, voice settings, notification app picker, streak list and shortcut browser. Snapchat launched on the A23. No real snap was taken, saved or sent. Goldy looks for an unambiguous foreground camera shutter and asks for a new explicit Save command within the short preview window. Otherwise it leaves the action to the user. The streak tracker uses local nicknames and manual check-ins. It cannot synchronise Snapchat’s streak history.
- The system camera remains the default. Only an opted-in question may request a transient centre crop of a validated Samsung Camera viewfinder. Protected windows fail closed. The live view fallback uses CameraX. No personal camera frame was sent during QA.
- The A23 had an expired account session. No account was selected for the owner and no goal, notification filter or streak was saved on their behalf. Live user speech, the full authenticated mobile AI session, third-party controls and iOS execution still need human verification. Samsung’s floating accessibility shortcut can overlap right-edge controls. It was left unchanged.

## Production services

At release verification, goal starter, practice and companion were version 3, voice practice was version 2 and the media worker and router were version 11. The six deployed entrypoints matched the tested deployment sources after server configuration. The in-app voice key is in Supabase server secrets only. The hosted Voice Agent passed an English/Hinglish text exchange and the server received a signed audio ticket. No phone number, subscription, outbound campaign or live audio conversation was used. The tool-free Managed Agent returned a synthetic family draft in a separate test session. The temporary session was discarded.

Nineteen synthetic Sarvam MCP responses passed the final validation replay after targeted corrections and retries. These cover nine starter plans and ten exercises. Other combinations were checked with simulations. The application returns a recoverable error on unusable output, quota denial or service failure. It does not silently publish, send, pay or add reminders based on model text.

The Android model is the [ReDimNet2 B2 waveform export](https://huggingface.co/ne0xlabs/redimnet2-onnx/tree/c8a3e3ac8e363aaf5e398fbb0fabe0b4973c6509) from the [Palabra.ai project](https://github.com/PalabraAI/redimnet2). Its attribution, pinned digest and MIT license are packaged in the application assets. Keep production deployments separate from test fixtures.
