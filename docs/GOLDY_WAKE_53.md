# Goldy 5.3 offline wake phrase

## How setup works

Open Voice → Listen → Set up wake phrase after enabling voice matching. Record “Hey Goldy” twice, once per tap. Each recording lasts up to five seconds. Turn on **Extra time** for eight seconds or tap **Finish** after speaking. No speech is recorded until the user presses Record. Changing the recording time does not change the microphone permissions or the owner checks.

A quiet sample, clipping, room noise, an interruption, a long gap, an owner mismatch and two different phrases produce distinct retry guidance. If the second sample fails, the first accepted pattern stays in memory for the next attempt. Start over, Cancel, loss of window focus and leaving the screen discard the unfinished setup.

Each recording must independently match the enrolled owner. The two recordings must also agree with each other. The setup checks acoustic similarity and does not transcribe the words. The user must actually say “Hey Goldy” both times. The app keeps only compact acoustic patterns in account-scoped local preferences. The setup sends no audio online. It replaces an existing pattern only when both new samples pass. **Remove offline phrase** removes the saved patterns. Changing the enrolled voice also clears them.

## Runtime boundaries

- The current Android owner filter requires fresh voice enrollment. Only an eligible match against both saved patterns may use the short wake check, which keeps the 0.86 minimum similarity and pitch and spectrum checks. The result can only acknowledge a local phrase or be discarded. A rejected short match is never retried as a cloud command. Every other clip, including an old single-pattern wake, must pass the full speaker check before transcription or action. There is no automatic enrollment or learning from an unverified clip.
- A local match can acknowledge listening and open a follow-up window. Its path has no transcript, typing, call or command handler. The next clip must pass the full owner check on its own. Playback, stop-only audio, dictation and active calls exclude local matching. The engine checks consent, session and current owner again before acknowledging.
- The echo cooldown remains 420 ms. Normal transcription handles verified clips that miss the local matcher, subject to the original stop, payment, private-field and call rules. The wake chime works locally. Follow-up requests may still need internet access.
- The parser retains compatibility with existing single-pattern preferences. Re-enrollment clears saved wake patterns. Choosing **Record again** upgrades them to paired patterns. Both formats live under the same account-specific key. Stored patterns are private, and checksums detect corruption only.
- The paired matcher estimates room noise from quieter parts of the clip, suppresses steady noise in each frequency band and trims silence. It checks the whole speech span before compressing brief internal pauses. It does not search for a matching subsequence inside a longer command. Two calibrated patterns provide examples of the user's pace. The confirmation distance limit is 0.135. At inference the nearest example must be within 0.090 and the other within 0.145. A larger recording window gives more time to begin speaking. A phrase itself should still be short, about 0.3–2.5 seconds.

## Wake calibration verification on 26 December 2026

The enrollment and isolated recognition measurements below predate the stronger command speaker check. They evaluate the short-phrase filter and timing changes. They do not measure the new model’s identity accuracy.

All measurements below are component checks on Windows and Java 17. They use generated speech, deterministic noise and artificial waveforms. They include no personal recordings, microphone input, live credentials or real account data. Speech was generated with Windows speech synthesis and eSpeak NG. Inputs were canonical 16 kHz mono 16-bit PCM WAVs. Duplicate base waveforms were removed from the phrase probe sets. Re-rendering the same base example under seven conditions creates correlated trials, so these counts do not estimate user or population accuracy.

### Enrollment

Ten synthesis settings each supplied the app’s English voice enrollment passage and an isolated “Hey Goldy” at seven rates. Each test paired the normal rate with one of six other rates. The synthetic enrollment vector was rounded to five decimals as in Android. Each comparison used the same owner gate, and both clips were checked independently. A successful new enrollment had to serialize and parse again. The baseline modeled the previous 2.8-second cap and single-pattern confirmation. These are simulated audio windows, without UI or recorder timing.

| Simulated condition | Pairs | Previous 2.8 s | Default 5 s | Extra time 8 s |
| --- | ---: | ---: | ---: | ---: |
| Clean | 60 | 55 | 60 | 60 |
| Lower gain | 60 | 50 | 54 | 54 |
| Light hiss | 60 | 55 | 60 | 60 |
| Moderate hiss | 60 | 53 | 60 | 60 |
| Hiss plus low hum | 60 | 55 | 60 | 60 |
| Delayed echo | 60 | 54 | 60 | 60 |
| Speech starts after 3.28 s | 60 | 0 | 60 | 60 |
| Speech starts after 5.90 s | 60 | 0 | 0 | 60 |
| **Accepted pairs** | **480** | **322** | **414** | **474** |

Six quiet pairs failed the unchanged speaker check even with extra time. The deliberately late starts account for much of the increase. Excluding both late-start conditions, 322 of 360 pairs passed previously and 354 of 360 passed in either new setting.

### Isolated wake recognition

Six settings were used for tuning, then four additional eSpeak settings were held out for evaluation. Templates were formed from the ordinary rate and an adjacent rate. Probes included faster and slower renditions, different intonation, a pause between words, commands appended to the wake phrase, stop and call phrases, and similar words. The harness applied clean, lower gain, two levels of hiss, hiss with low hum, echo and delayed onset to each distinct probe. It called the matcher directly on each waveform, independently checking the acoustic owner score. The recognition figures exclude microphone detection and chopping, user interface, network and cloud speech recognition.

| Group | Wake probes | Previously passed both checks | Now pass both checks | Other phrases | Previous false phrase matches | Current false phrase matches |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Tuning | 378 | 130 | 242 | 4,312 | 1 | 0 |
| Held out | 224 | 112 | 190 | 1,232 | 3 | 2 |

On the held-out voices, the two remaining confusions were “Hey Golden” and “Hey goalie”. Both also passed the synthetic speaker comparison. No local phrase match can invoke a command directly. Verified commands containing additional speech still need the normal transcript path.

### Owner limitations

In the first six settings all 42 clean same-setting wake clips passed the existing long-sample speaker check. The same speaker-only filter also accepted 18 of 30 ordered cross-setting comparisons. Adding the phrase check reduced the cross-setting matches to 2 of 30 in both versions. Two different Windows speech options matched one another. Among the four additional settings the combined test matched 0 of 12 cross-setting probes in both versions. These are synthetic voice settings, not independent human speakers. Goldy’s acoustic filter cannot establish identity with certainty and must never authorize sensitive actions on its own.

### Automated checks

An isolated Kotlin 2.1 compiler check included the five edited production files, the Android classes and the Compose compiler plugin. The focused JUnit run passed **55 tests**, with **0 failures** and **0 timeouts**, including 13 new calibration tests. The new tests cover enrollment, every retry reason, previous-format compatibility, corruption, noise, pauses and all 64 combinations of the local wake policy flags. Initial attempts at isolated compilation lacked the project’s Android friend path and Compose API classpath. Those attempts ran no tests.

A warm host run of 200 paired pattern decodes and comparisons averaged **0.903 ms** using a synthetic test waveform. This excludes the owner filter and live audio collection. An Android release build, live Samsung microphone tests, accessibility checks on the setup dialog, multilingual human speech and background-call interactions require separate validation. No Bixby or Google latency comparison was performed here.

## Steady recorder and turn handling

The Android listener feeds one continuous recorder into a common Kotlin speech segmenter. Partial reads now fill a 1,600-sample frame before advancing voice timers. The pre-roll keeps at most six 100 ms frames including the onset. A stable room sound can update the noise estimate even after a false speech onset. Short clips retain the 600 ms silence setting, or 800 ms inside a follow-up. Sustained speech gets 900 ms after six voiced frames. The longer-pauses setting allows 1,100 ms. The extra time can add up to 300 ms to a sustained request. Playback overlap remains interruption-only. Truncated clips at the 13-second limit and their immediate continuations cannot issue ordinary actions.

Only two waiting clips can sit behind the active transcription. Clips awaiting processing for over 3.5 seconds are discarded. Overflow prioritizes interruption-only audio. Discarded audio and processed WAV buffers are cleared. An identified stop goes to the front of the UI queue and clears waiting audio. No network-based stop can be guaranteed through a connection failure, an unverified voice, a delayed or dropped clip, or an unrecognized phrase. The local Stop button remains important.

A verified wake arms a single follow-up. A rejected speaker closes the matching turn. An ordinary command no longer extends the window indefinitely. The owner, session generation, enrollment and call context are rechecked. A later wake or dictation cannot repurpose an older turn. A camera-only continuation requires the same fresh owner, the same active preview window, an exact supported scene question and completion before the six-second deadline. Its window starts only after an approved response finishes speaking and the 420 ms echo guard has passed.

### Frame replay results

An offline Java 17 harness replayed the provided synthetic English, Hindi and Bengali WAVs at 16 kHz mono into the production Kotlin segmenter. For comparison, a simulation used the previous recorder's per-read counters. Each row has one trial per language. The old counts report single clips emitted. The new counts also require the complete signal span and exact PCM agreement with that interval of the input.

| Condition | Previous single clips | Current complete clips |
| --- | ---: | ---: |
| Original synthetic speech | 3/3 | 3/3 |
| 9% gain | 3/3 | 3/3 |
| Additional 450 ms pause | 0/3 | 3/3 |
| 9% gain and additional pause | 0/3 | 3/3 |
| Stationary 350 RMS noise | 0/3 | 3/3 |
| 25 ms short reads | 0/3 | 3/3 |
| 350 RMS noise and additional pause | 0/3 | 3/3 |
| Longer pauses with 650 ms added | 3/3 | 3/3 |
| **Initial matrix** | **9/24** | **24/24** |
| Additional 750 RMS noise | 0/3 | 3/3 |
| 750 RMS noise and additional pause | 0/3 | 3/3 |

The first implementation of noise adaptation still failed all six additional 750 RMS trials. Expanding its bounded room estimate resolved those six simulated cases. The tests cover audio boundaries only. Passing capture does not establish speaker acceptance or cloud transcription accuracy. The three base signals were reused across conditions.

The isolated Kotlin/JUnit runs passed 40/40, 42/42 and 43/43 as tests were added, with no failed or timed-out tests. The final isolated Kotlin 2.1 check also compiled the Android voice engine against the updated speaker and camera APIs and passed the same 43/43 tests with 0 failures and 0 timeouts. These overlapping runs are not additive. The last run covered 21 new capture, queue and turn tests plus existing wake and owner-policy tests. No physical phone, live call, personal audio, external service, or microphone was used for these replays.
