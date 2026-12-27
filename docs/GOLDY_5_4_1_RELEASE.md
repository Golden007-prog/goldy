# Goldy 5.4.1 • Android build 16

[Android installer](https://goldenskaraoke.in/downloads/goldy-5.4.1.apk) · [SHA-256](https://goldenskaraoke.in/downloads/goldy-5.4.1.sha256)

## For rooms with other voices

1. In **Voice → My voice**, use a quiet 12-second reading. On an eligible older installation you may use **Use my saved reading**. Re-enrolling clears earlier wake and stop patterns. The online clone is optional.
2. Use **Test my voice** after enrollment. The trial checks one sample locally. It has no transcription, command or enrollment route. See how it responds to a short sentence at the distance where you normally use the phone.
3. Under **Hands-free**, leave **Overlapping voices** enabled. If a quiet room has strong echoes, compare a few local trials with this option off. Turning it off leaves the regular speaker checks enabled.
4. Teach “Hey Goldy” and “Goldy stop” separately. Re-record the wake if a previous setup misses you. Existing patterns retain their original comparison. **My voice → Test “Hey Goldy”** checks the stored pair and your speaker profile without opening a listening turn.
5. Choose **Wake first** and **Start listening**. Wait for the chime before your question. The wake phrase and short speaker check can only acknowledge or stop. Your next request gets a separate command speaker check. A rejected follow-up closes the turn. In the default listening mode matching audio can go online for transcription before a wake phrase, even when no command is run.

## Command checks

The physical Galaxy A23 ran an offline instrumentation package with synthetic speech samples. No microphone, contacts, account voice sample or network transcription was needed. Settings 0–11 were reused for development, 12–15 were additional synthetic settings used to evaluate commands. The app and the test harness use the same speaker model and decision code. No claim about the owner’s live speech follows from these measurements.

| Accepted on the A23 | Original 12 settings | Additional four | Total |
|---|---:|---:|---:|
| Matching single voice | 27 / 36 | 6 / 12 | 33 / 48 |
| Different speaker | 0 / 396 | 0 / 324 | 0 / 720 |
| Changed speaker during a request | 0 / 132 | 0 / 108 | 0 / 240 |
| Equal-volume overlap | 0 / 12 | 0 / 4 | 0 / 16 |
| Second speaker at half amplitude | 2 / 12 | 0 / 4 | 2 / 16 |
| Matching voice with seeded noise | 8 / 12 | 1 / 4 | 9 / 16 |

All 16 synthetic enrollments and 1,056 command probes completed with zero errors or skips on the first candidate. The final wake revisions are separate from these command decisions. On the original 12, build 15 had accepted one wrong speaker, four quieter overlaps and 27 matching commands. The new command windows reduce redundant comparisons for long speech. No command similarity threshold was relaxed.

From the same 36 matching clips in the two A23 runs, mean verification time fell from about 271 to 254 ms, and the 95th percentile from 780 to 598 ms. Median time rose slightly from 203 to 207 ms. These estimates use logged whole milliseconds and include rejected attempts. The new overlap check added a median 10.7 ms across 46 otherwise eligible samples. Initial model loading took about one second. The listener now starts loading it in the background after checking consent.

A larger desktop replay included 1,788 cases. For the revised command check, enabling the overlap filter cut accepted overlaps from 266 to 153 of 924. The same filter reduced accepted owner clips from 173 to 171 of 336. Across all changes the previous release accepted 179 of those 336. Short interruptions, distant voices and room reflections remain challenging. These are repeatable inputs, not independent human participants.

## Wake checks

The initial build detected too few of the new settings. Zero of four new settings completed two-take wake setup. A comparison of repeated “Hey Goldy” recordings showed sensitivity to changes in pitch and emphasis. Newly taught pairs compare the overall frequency contour and the full frequency patterns. The short speaker check considers both local enrollment profiles. It cannot authorize command audio.

Ordinary isolated paired wakes check after four quiet 100 ms frames. In **Wake first** an isolated match can finish after two frames. Longer pauses retain four frames for the wake and the normal extended budget for non-matches. The 420 ms playback guard is unchanged. Only a local candidate can bypass a pending network request. These frame counts are separate from measured response latency.

New patterns compare two user-approved samples twice. A smoothed contour checks the general sound over time. A second comparison against both original frequency patterns vetoes matches where smoothing hid a difference. The same full-band limit applies at enrollment and load time.

| Desktop wake replay | Matching voice accepted | Other voices accepted |
|---|---:|---:|
| Previous paired matcher with its speaker check | 182 / 228 | 0 / 2,508 |
| Contour candidate and new speaker check | 195 / 228 | 16 / 2,508 |
| First full-band comparison | 195 / 228 | 0 / 2,508 |
| Final contour and full-band checks with speaker verification | 197 / 228 | 0 / 2,508 |

The 16 mistakes in the intermediate candidate came from variations of a single speaker pair. The final pattern check also rejected all 864 other-utterance and 432 appended-speech cases. For this desktop comparison, two versions of each source were used as simulated enrollment. The same 12 synthetic source clips supplied 19 transformations per voice. The trials measure matching conditional on having a pattern. Voice identities, noise and tempo changes in the replay were correlated. Independent setup recordings were tested separately on the A23.

On the first A23 check of the full-band rule, six of eight voices could enroll. Three paired wake samples matched directly and only two matched through the streaming simulation. Shifting the prefix of the exact same clip exposed 20 ms analysis frame sensitivity. On a borderline short-phrase score the final check repeats the measurement once with a half-frame (10 ms) offset and keeps the same thresholds. It does not repeat a failed or invalid model call. A more variable pair can match through a close agreement with one recording plus a bounded difference from the other. Both recordings, a validated owner and an isolated phrase remain necessary.

### Final paired wake test on the A23

The final build loaded all 20 synthetic enrollment passages without execution failures. Eight voice settings had independent recordings for setup, recognition and stop phrases. Up to five attempts were allowed to find two matching setup samples. All six wake recordings per setting had distinct file hashes. The eight settings had already been used during development, so this is a regression check.

| Stage | Accepted or completed |
|---|---:|
| Wake setup with two agreeing samples | 7 / 8 |
| Separate recording checked as a single WAV | 5 / 7 |
| Same recording through the 100 ms streaming simulation | 6 / 7 |
| Different speakers through the full paired streaming check | 0 / 133 |
| Non-wake or stop utterances classified as a wake | 0 / 22 |

All six streaming matches were detected after two quiet frames in Wake first. The wake-specific speaker check took 98 ms at the median on 20 same-setting probes. Measuring one paired template comparison took 2.2 ms at the median. The two measurements exclude the pause, playback and network. They do not measure the total time from speaking to a response.

The short speaker check alone accepted 14 of 380 other-speaker comparisons. The additional paired phrase requirement matters. Never use a short match to authorize an action. One setting could not complete wake setup and one paired setting missed the streamed phrase. Real room conditions, speech outside the samples and the owner’s own recordings remain unverified.

## Repeating the evaluation

Use the cached Gradle command in [AGENTS.md](../AGENTS.md), including `:androidApp:testDebugUnitTest` and `:androidApp:assembleReleaseAndroidTest`. The opt-in synthetic test harness reads local, ignored 16 kHz mono PCM WAVs from `build/speaker-fixtures` in the separate instrumentation APK. Files use `test-<voice>-<item>.wav`. Items 0 and 1 are an enrollment passage and isolated wake. Items 2 through 4 are commands. Items 5, 6, 8, 9 and 10 are independent wake setup attempts. Item 7 is a stop phrase. For the 20-setting wake-only run, settings 16 through 19 only need command item 2. Keep these files out of the release APK and source control. The test flags are `-e fixtures 16` for the full command run and `-e fixtures 20 -e wake_only yes` for the expanded wake run.

The phone samples use synthetic voice settings. Neither the command nor the wake evaluation measures the owner in a room with another person. Guaranteed recognition, rejection of every nearby speaker and faster responses than competing assistants have not been established.

## Release verification

The cached Gradle 8.12 build passed 882 shared and 62 Android tests. All seven offline edge suites passed 176 tests. Combined total was 1,120 passing tests, zero failures or timeouts. The APK contains the local speaker model. It contains no WAV files or test fixtures. Android signatures v2 and v3 matched the App Links certificate.

The Android APK is 60,379,978 bytes. Its SHA-256 is `eaf7fc486269ccccb22649703d561b62e4f27044d54699848af9fc502771870d`. The iOS version metadata is synchronized. Speaker inference and the phone checks in this release are Android-specific. No iOS hardware was tested.

The [release site](https://goldenskaraoke.in/) and APK responded with HTTP 200. The installed A23 APK, local signed output, published checksum and downloaded file agreed. Vercel served deployment `dpl_6mdrESRG2Xd18dhh6hheFfDHfWXR`. The separate test package was removed.

Nine screenshots were inspected including one before the update and eight on the published build. They covered Home, black and white Hands-free and My voice screens, the two local test dialogs and the wake settings. The test dialogs label the button **Start check** although the hint still refers to Record. Samsung’s floating accessibility shortcut appears over some right-edge content. Neither local recording was initiated during the screen review. Verification left the saved profile intact. The phone showed listening, a paired wake and overlap filtering enabled. Wake first still requires the user's separate stop phrase. The final process log showed one recorder opening, no closures during observation and zero retained AndroidRuntime errors. Package updates and instrumentation restarted the app earlier in the run.
