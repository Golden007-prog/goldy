# Goldy local voice

`goldy-voice` processes signed 16 kHz mono PCM. The library has no microphone, network client, storage, clipboard or action dispatcher. The caller supplies a local embedding function for the bundled RedimNet model. Each input is a peak-normalized float waveform with tensor shape `[1, sample_count]`. A missing result, invalid vector or interrupted verification cannot pass the command gate.

## Integration

1. Load the active account's 20-value print and two 192-value prototypes with `VoiceProfile::from_android`. Use `enroll` only for a reading the person explicitly chose to save. Keep profiles in the host's private account storage. Never log them.
2. Feed each recorder read to `SpeechSegmenter::push` with the monotonic read start in milliseconds. Use `CaptureState::after_playback` to enforce the 420 ms guard and set `muted` on manual handoff. Reset the stream on interruption. Discard the segmenter, queue and pending turns on Stop or account change.
3. Parse saved wake and stop patterns separately. `WakeTemplate::parse` accepts wake1, wake2 and wake3. `Calibration::add` requires each new setup take to pass speaker verification and produces only wake3. Check `conflicts` before replacing either pattern.
4. The background path can use `policy::Phrases::isolated` for early detection and `classify` for local decisions. `Acknowledge` opens a short turn. `Pause` can only stop listening. `VerifyCommand` still requires the full command gate and an owner-bound live context. A private waiting clip stays local.
5. For every command, verify the entire original recording. The acoustic floor is 0.86. Each embedding window and their mean must reach 0.575. Adjacent windows must reach 0.35 similarity with one another. The local overlap veto is enabled by default in rehearsal. Only the wake and stop comparisons can use bounded gain and one borderline retry at a 10 ms offset.
6. The host checks consent, account, generation, permissions, turn identity, age, call, camera and playback state before and after inference, before any upload and again before dispatch. Only trim the quiet tail with `upload_samples` after approval. The Android adapter invokes the speaker checks through JNI. Android still owns its live recorder, scheduling and platform actions.
7. `rehearsal_while` erases the supplied WAV before verification and returns local feedback. It never creates an enrollment or issues an upload or execution receipt. Use the session check to cancel if the dialog loses focus or the account or settings change.

## Offline checks

Run from the repository root with the locked dependencies available.

```bash
cargo test --offline --locked -p goldy-voice
cargo clippy --offline --locked -p goldy-voice --all-targets -- -D warnings
```

The tests use deterministic non-speech signals, fixed embedding vectors for decision boundaries and Kotlin regression values. They cover damaged WAVs, partial reads, pauses, echo, fan noise, interruptions, speaker changes, overlap, template formats, rehearsal cancellation and discarded buffers.

### Cross-check against Android's Kotlin implementation

The optional Linux comparison uses JDK 17, FFmpeg with Flite, compiled Android debug classes and the two verified desktop jars cached by `tools/replay-speakers.sh`. It verifies the jars and the tracked model before use. `GOLDY_KOTLIN_BUILD` defaults to this checkout and can point to an isolated reference checkout built from the same Kotlin sources.

```bash
cargo build --offline --locked --profile mobile --lib -p goldy-ffi
export GOLDY_VOICE_JNI="${CARGO_TARGET_DIR:-$PWD/target}/mobile/libgoldy_ffi.so"
bash rust/crates/voice/tests/compare_android.sh
```

Without `GOLDY_VOICE_JNI` the comparison checks the Rust library and Kotlin only. The two Java files under `tests/jvm` are test adapters. They reuse the existing Kotlin classes and CPU ONNX session through local pipes. The check generates synthetic inputs in memory, compares enrollment values, serialized wake3 pairs, speaker verdicts, segmented PCM, onset times, early flags, trailing silence and local wake or stop decisions. It does not contact a service, record anyone or exercise a phone.

The three Flite settings are development regressions. Offsets of a given take are correlated. Matching the reference can include a miss in both implementations. A pass does not establish live owner accuracy or a release approval.

### Observed Linux development run

On the x86-64 host, the Rust library and host JNI shared object agreed with the compiled Kotlin reference from `ca70b81` for all 30 probes in each of the command, short wake and stop speaker checks. The run used JDK 17, FFmpeg 7.1.5 Flite (`slt`, `rms`, `awb`), the pinned ONNX Runtime 1.23.2 CPU session and the repository model. All three settings completed profile enrollment, paired wake setup and paired stop setup.

For each setting, an independent synthetic phrase was shifted by 0–90 ms in 10 ms steps. Both implementations produced the same segmented PCM and decisions, including 30/30 wake matches and **29/30 stop matches**. The `awb` stop take missed at offset 1,440 samples (90 ms). The command speaker check rejected all three different-speaker probes, three handoffs, three equal overlaps and three quieter overlaps in this small comparison. These counts describe the fixed parity inputs only. Each playback was synthetic and multiple trials reused the same signal.
