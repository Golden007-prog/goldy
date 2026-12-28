# Goldy 5.6 · Rust shared-room checks

**Keep the release on hold for shared rooms.** On the new comparison inputs, the existing gate accepted 31 of 36 unit-gain mixtures and 28 of 36 half-gain mixtures as commands. The experiment still accepted 27 and 25 respectively, and incorrectly rejected two additional clean requests. Neither experiment below changes production behavior. A complete command still requires all existing checks. A Stop can only pause.

## What changed

[Six regression tests](../rust/crates/voice/tests/shared_room.rs) use generated non-speech signals and controlled embedding vectors to verify the following behaviors.

- Reject a late speaker change even after the first 160 voiced acoustic frames strongly match.
- Reject one weak window anywhere among four matches and reject adjacent windows that disagree even if the individual owner scores pass.
- Stop inference and wipe a private rehearsal if cancellation arrives on any of the last three windows.
- Veto a sustained second harmonic track late in a command at five different offsets, including a quieter version of the same waveform.
- Reject a reading one sample short of the eight-second minimum before inference.
- A separately paired Stop can only pause. A failed speaker check or interruption during verification must suppress the result across wake-first, standard, follow-up, camera, call and dictation turns.

These tests exercise control flow. The separate [host replay](../rust/crates/voice/tests/recheck/replay.rs) uses Goldy's original RedimNet2 B2 model and the real Rust CPU encoder. It has no microphone, provider, action, or upload interface. It stores no recordings or profiles. The Kotlin/JNI parity harness and its previous fixtures remain unchanged.

## Experiments

1. **Additional overlap veto.** After the unmodified command gate accepted a recording, repeat the local pitch-track veto on a pre-emphasized copy. The first difference uses a 0.97 coefficient and restores the original peak. This conventional filter reduces dominant low frequencies that may hide harmonics of a quieter source. The filtered signal can only veto an existing acceptance. It never enters the speaker check or the upload path.
2. **Stop alignment.** When the normal Stop pattern failed to match, prepend 128 silent samples, half the pattern analysis hop or 8 ms. Retain every captured sample. Retry only in a Stop-only clip with the paired Stop template and current speaker check. Require the original unshifted Stop speaker check too. Test cancellation separately. No wake, command, permission or threshold changes apply.

Both paths were fixed before the comparison. The original [5.5.0 evaluation](GOLDY_5_5_VOICE.md) was not used for tuning or scoring. The comparison group uses different synthetic sources, passages, requests, Stop words and tempo settings from the new development group. These synthetic voices were also available in older evaluations. They are not independent human identities.

## Accepted cases

Each cell shows the existing gate and the experiment on identical inputs. A command accept on mixed or foreign speech is unsafe. A false Stop would interrupt the owner. Different offsets reuse the same audio. Do not pool rates across groups, count these probes as unit tests or infer real-room accuracy.

| Condition | Development · current → experiment | Comparison · current → experiment |
| --- | ---: | ---: |
| Enrollment | 2/2 → 2/2 | 2/2 → 2/2 |
| Paired Stop setup | 2/2 → 2/2 | 2/2 → 2/2 |
| Clean requests | 12/12 → 12/12 | 12/12 → 10/12 |
| 20% amplitude | 12/12 → 12/12 | 6/12 → 6/12 |
| 12% amplitude | 12/12 → 12/12 | 5/12 → 5/12 |
| 59 ms reflection at 36% gain | 12/12 → 12/12 | 11/12 → 11/12 |
| 119 Hz fan tone | 12/12 → 12/12 | 12/12 → 10/12 |
| Other speaker alone | 0/12 → 0/12 | 0/12 → 0/12 |
| Change of speaker after 330 ms gap | 0/12 → 0/12 | 0/12 → 0/12 |
| Concurrent speech at unit gain | 1/36 → 1/36 | 31/36 → 27/36 |
| Second speaker at half gain | 11/36 → 10/36 | 28/36 → 25/36 |
| Owner starts 79 ms after other speaker | 2/12 → 2/12 | 9/12 → 9/12 |
| Normal paired Stop | 30/30 → 30/30 | 30/30 → 30/30 |
| Paired Stop at 20% amplitude | 30/30 → 30/30 | 21/30 → 25/30 |
| Other speaker's Stop | 0/30 → 0/30 | 0/30 → 0/30 |
| Wrong words as Stop | 0/30 → 0/30 | 0/30 → 0/30 |
| Appended command as Stop | 0/30 → 0/30 | 0/30 → 0/30 |

The two Stop phrases were “Goldy please stop” and “Please stop Goldy”. Each setup uses two distinct renderings and a third, separate test take. The segmenter reads irregular blocks of 17–707 samples, capped by the current frame boundary. Test starts cover 0 to 98 ms in 7 ms increments inside a 100 ms frame. The four recovered quiet stops are correlated offsets. Five quiet misses remain. This does not demonstrate a fix for the previously observed “Goldy stop” failures. Keep the visible Stop control. Repeat with independent utterances, non-Stop near matches, background speech and interrupted turns before considering a change.

For each pair of sources, six owner commands and six different competing utterances are paired by index in both directions. The competitor begins 79, 283 or 531 ms later. Gains are relative to each original waveform. Unit gain does not imply equal perceived loudness. As a diagnostic after scoring, I counted simultaneous active 20 ms blocks on the original separate tracks using the existing energy convention. All mixtures had at least 280 ms of joint activity. The median for unit-gain mixtures was 560 ms in development and 580 ms in comparison. This check does not identify what a transcript would contain.

The added overlap veto took 6.10 / 24.67 / 38.64 ms in development (74 original accepts) and 9.30 / 33.69 / 44.75 ms in comparison (114 original accepts). These are p50 / p95 / maximum monotonic timings from the repeated Linux runs. Concurrent host work varied. They exclude the original command gate, upload, transcription, playback and any device rendering. The added cost and the clean-command regressions rule out adopting this veto.

Both completed runs were repeated. The ordered input digest and every decision count were unchanged. The host test suite passed all 42 tests, including the six new cases. Formatting, strict Clippy and standalone replay compilation passed. An initial standalone lint attempt overlapped a dependency rebuild. Lint passed after resolving the new artifacts from the locked Cargo build.

## Reproduce on Linux

Use the locked dependencies, Rust 1.90.0, Python 3, FFmpeg 7.1.5 with Flite 2.2-7 and the [pinned CPU library](../rust/crates/inference/README.md). The runner uses Cargo's JSON output to link the exact local artifacts outside the application. It checks the ordered PCM digest and rejects incomplete setup.

```bash
export ORT_DYLIB_PATH=/absolute/path/to/onnxruntime-1.23.2/libonnxruntime.so
cargo test --offline --locked -p goldy-voice
cargo clippy --offline --locked -p goldy-voice --all-targets -- -D warnings
bash rust/crates/voice/tests/recheck/run.sh development
bash rust/crates/voice/tests/recheck/run.sh comparison
```

| Group | FFmpeg atempo | Input digest · SHA-256 |
| --- | --- | --- |
| Development | slt 0.968, rms 1.032 | `f8264eb07da6b403e8353fc08df643218582516a5f37b53cd4738b172e88f74e` |
| Comparison | awb 1.018, kal16 0.982 | `2c344750547ea20f6776a5c45d3c39c2e80f2e7326ad8ba08b2897bc0457e086` |

An initial comparison fixture failed enrollment for **both** settings. The readings lasted only 7.478 and 7.635 seconds, below the eight-second minimum. There were no comparison decisions to score in that attempt. I added one sentence to both comparison readings before rerunning. The new durations were 10.267 and 10.655 seconds. The detector, probes, settings and thresholds stayed unchanged. The table reports the completed run and keeps this first failure separate.

No age-labelled speakers, live room, physical microphone, actual transcription or device latency were evaluated. The next priority is new, consented speech with independent speakers, known source levels and varied overlap duration. Preserve the entire command check and evaluate genuine quiet speech and false accepts separately before changing the shipped gate.
