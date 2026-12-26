# Goldy 5.1.1 • Android release 10

[Website](https://goldenskaraoke.in) · [Signed APK](https://goldenskaraoke.in/downloads/goldy-5.1.1.apk) · [SHA-256](https://goldenskaraoke.in/downloads/goldy-5.1.1.sha256)

Released 26 December 2026 for Android 8 and later. The signed file is 15,493,703 bytes. SHA-256 `30b7d1c871fd350c810cfed071e6ff1c9fcde451de78efd09eb52d44afebeee9` matched the local file, the public download and the installed base APK on Samsung SM-A235F, Android 14. Android v2 and v3 signatures verified against the release certificate in App Links.

## Using Goldy

Home opens with one voice graphic, camera access and a text field. Goals groups all seven everyday areas. Voice separates hands-free setup, voice enrollment, shortcuts, writing tools, reading and scanning, calls, speaking voices and permissions.

| Goal | What works |
| --- | --- |
| Read More Books | Track a book or daily page goal, schedule reading, ask for a simpler sentence, or review a photographed book page before uploading. |
| Hit the Gym | Pick a session length, log training, skip an unavailable day and plan around upcoming events without wiping the week. |
| Save More Money | Compare prices you enter, including pack size, shipping, discounts and a local quote. Set a reminder before an offer expires. |
| Learn a New Skill | Choose a track, open a publisher lesson, mark it done and schedule practice. |
| Stop Procrastinating | Use a prioritized task list, career-specific next step, persistent focus timer and breathing exercise. Focus minutes measure timer use, not device-wide screen time saved. |
| Call Family More | Plan a call, prepare a greeting or open WhatsApp to review and send it. |
| Post More Online | Keep offline ideas, edit drafts, queue a posting time, open the share sheet and explicitly mark a post published. |

[The reminder catalog](EVERYDAY_SCENARIOS.md) contains 210 authored activities with 7 weekdays and 288 time slots each. All 423,360 indexed requests were parsed and dispatched to an in-memory scheduler. This measures distinct reminder choices, not that many independent app capabilities, physical alerts, or spoken tests.

## Device findings

- The first A23 test scheduled a 06:30 reminder. It reached Android at 06:30:39.449 and fired at 06:32:09.448. This exposed rounding of the clock time as well as OS batching. Build 10 passes the absolute clock instant to Android. The second test requested 06:42:00.000 and fired at 06:42:00.009. A notification record was present. Access was already available on this device. No permissions were silently granted.
- Android can delay delivery without precise timing permission. The user can choose it in **Voice → Access**. Future alerts created by this build are restored on normal boot, rechecked by account, and replaced or cancelled using a revision. Physical reboot was not tested. [Android alarm behavior](https://developer.android.com/develop/background-work/services/alarms/schedule)
- A real English-to-Bengali translation returned translated text and pronunciation. The first online plan for learning video editing returned a placeholder. The revised worker now validates the four actions, tries one alternate chat request for unusable output and rejects a second invalid result. The device returned an actionable Bengali plan on retest.
- CameraX showed a live product and Bengali explanation. Startup under poor lighting now checks for usable frames and offers lighting and restart controls. Book-page review and recognition have offline coverage. No real book page was submitted for testing. The user must approve any book page. [Sarvam’s default retention is 45 days](https://docs.sarvam.ai/doc-ai/resources/data-retention).
- Home, the goals, routine time chooser, microphone setup, permissions and online tools were inspected. No AndroidRuntime error was present in the retained log sample. The earlier build 9 graphics sample recorded 452 janky frames out of 17,119. No sustained rendering rate or zero-crash guarantee is implied.
- The Vercel installer was checked on desktop, phone and tablet layouts. Menu, motion pause, goal selection, language examples and FAQ worked. Public HTML, CSS, JavaScript, hand artwork, font, App Links and sign-in callback returned HTTP 200 and matched the staged bytes. The two native app builds and static site were published through the existing Vercel project. Only Android APKs are offered directly.

## Limits and privacy

Record your own sample to enable Android owner matching. A local match filters speech and can make mistakes. It must not authorize financial activity. Without a valid enrollment, commands can be typed. Listening sends matching speech for transcription. A separate opt-in controls whether a new reference recording can be kept for online cloning. No one else's sample was used to simulate enrollment, wake recognition or a live clone.

“Goldy stop” cancels listening and pending replies. In-app recording handoff uses the existing AudioRecord coordinator. Android screen access requires explicit OS permission and an accessible target. Protected, private and payment inputs remain blocked.

Goldy does not automatically answer a real call and leave the caller in silence. For supported incoming call notifications, the user can answer on the unlocked phone with **Start talking**. Stock SIM and WhatsApp calls on this device do not expose a verified two-way audio route for cloned speech. A local preview is not sent to a caller. Live call takeover, external telephony, a separate hosted Voice Agent and every language and speaker combination were not verified. [Android audio capture limitations](https://developer.android.com/media/platform/sharing-audio-input)

Price comparisons use provided quotes. WhatsApp and social posting still require final user action. No live checkout, personal message or social post was performed in QA. This Windows run did not build iOS or verify native iPhone reminders.

Cloud cloning and the book-page reader require a current sign-in. If a saved session has expired, use **Profile → Switch account** and sign in again with the same account. The app does not automatically renew expired sessions.

## Verification record

| Run | Passed | Failed | Timed out |
| --- | ---: | ---: | ---: |
| Initial native integration | 581 | 0 | 0 |
| Voice tools and scheduling | 615 | 0 | 0 |
| Signed 5.1.0 | 615 | 0 | 0 |
| Signed 5.1.1 | 617 | 0 | 0 |
| Final cached Gradle rerun | 617 | 0 | 0 |
| Final Deno tests | 50 | 0 | 0 |

The 617 include the 10,000-input fuzz suite and the separate calculator and reminder catalog tests. The Deno suite covers 18 Google session, 11 clone, 5 planning and 16 book-page cases. The tests mock external providers. Production has skydive-router v7, media-doc-worker v7 and book-page-reader v1. The live media worker was patched from its deployed source to preserve unrelated differences. Always compare again before replacing a whole function.

The website bundle excludes private files, personal screenshots and the reference media. To recreate the current download, run the cached Android release build and `tools/prepare-goldy-release.ps1` on the signing workstation. The script requires the original signing certificate and checks the app ID, version, release flags and APK signatures before copying the binary into the portal.
