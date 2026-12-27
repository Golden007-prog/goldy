# Private voice check on Android

Open **Voice → My voice** and choose **Test my voice** for a short command or **Test “Hey Goldy”** for the isolated phrase. Opening the check pauses Hands-free before the example appears. To listen again later, choose **Hands-free → Start listening** yourself.

1. If setup is incomplete, follow the hint and close the check. Recording a saved reading, turning on voice matching and teaching a wake phrase remain separate choices.
2. Optionally switch on **Extra time** for eight seconds instead of five. Tap **Start check**. If Android requests microphone access, grant it and tap **Check again** when ready.
3. Wait for **Listening**, speak once, then tap **Finish** or let the timer end. The command example can be spoken in your usual language. Goldy checks the sound of your voice without transcribing what you say.
4. Read the feedback and choose **Check again** or **Close**. **Stop and cancel**, Back, leaving the dialog and losing focus discard an active take. No retry starts automatically.

## What the result means

| Feedback | Evidence used on this phone |
| --- | --- |
| Missing setup | Sign-in, owner matching, enrollment and, for a wake check, a paired phrase are required. |
| Quiet, distorted, too short or noisy | The wake matcher’s own signal checks or the level, duration and clipping of a rejected command. Start and end hints are estimates based on sound at the edges. |
| Unexpected gap, extra sound or different phrase | The saved pair’s normal wake comparison. No speech recognition runs. |
| Possible overlap | The full Android command check reported its local overlap veto. Echoes, music and other sounds can look like two voices. |
| Couldn’t match | The ordinary local speaker check rejected the sample without a more specific signal. This result cannot identify who spoke. |
| Interrupted | A recorder failure, changed circumstances or an incomplete sample. Goldy discards the partial recording. |

A pass describes one sample. It never opens a command turn, authorizes another recording, or guarantees recognition in the room. The coach checks a manual recording, so it cannot diagnose the entire background listening, network or device audio path.

## Privacy and verification

- The dialog gets a result and no audio bytes. A fresh opaque token owns each private capture. A normal manual microphone stop, including one from an uploader, cannot retrieve or stop that capture. The private stop never resumes background listening.
- The temporary microphone buffer is bounded. Stop, reader failure, cancellation and completion clear PCM storage. The WAV is cleared even on verifier failure or coroutine cancellation. A late reader cannot write into a new attempt.
- The check receives local match functions only. There is no transcription, clone, profile write, storage, remote service or command dispatch interface. Paired wake and command checks use separate paths. Command hints are calculated only after a rejection.
- Permission, mute, playback and call state gate capture. An interruption counter invalidates active audio across new captures, playback or Stop. The dialog checks the account, enrollment, owner setting and relevant phrase or overlap preference before returning a result.

Run these host checks from the repository root with Gradle 8.12 and JDK 17.

```bash
gradle :shared:testDebugUnitTest --tests '*VoiceTrialTest' --tests '*ManualCaptureTest' \
  --tests '*WakeCalibrationTest' --offline --no-daemon --max-workers=2
```

The tests use synthetic signals and local substitutes for the speaker model. They exercise the decision logic, matcher, buffer ownership, interruption handling and cleanup. They do not measure recognition in a real room or Android microphone hardware behavior.
