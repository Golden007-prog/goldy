# Local CPU speaker encoder

`goldy-inference` provides a Rust binding to the same ReDimNet2 B2 export used by the Android client. The binary embeds the existing model, [notice](../../../androidApp/src/main/assets/speaker/NOTICE.txt) and [license](../../../androidApp/src/main/assets/speaker/LICENSE.txt). Startup checks the fixed 16,020,915-byte model against its SHA-256 digest. The `ort` binding uses API 23 of Microsoft ONNX Runtime 1.23.2. Its only requested feature is dynamic loading. Telemetry is disabled. No model downloads, JVM, microphone access, logging of speech, account store or command executor are needed.

Open `goldy_inference::Encoder::new() -> Result<Encoder, String>` on a worker thread. Handles reuse one process-wide CPU session. Initialization failures persist until the process restarts. `encoder.encode(&[f32]) -> Option<[f32; 192]>` takes one mono 16 kHz normalized waveform from `goldy_voice`, checks the model input and output shapes and rejects non-finite or empty output. The borrowed waveform and returned embedding belong to the caller. The encoder clears the model output tensor after copying it.

Use `|samples| encoder.encode(samples)` as the callback to `goldy_voice::enroll` or `goldy_voice::rehearsal_while`. The voice layer owns segmentation, comparisons and overlap checks. The host must enforce capture permission, account isolation and cancellation and drop late results. Inference alone grants no permission to transmit speech or act.

## Runtime setup

On desktop, set `ORT_DYLIB_PATH` to an absolute path in a trusted, access-controlled installation directory before launching Goldy. The loader verifies the raw platform library against hashes of the files in the pinned `com.microsoft.onnxruntime:onnxruntime:1.23.2` archive. There are pins for Linux and macOS x86-64 and arm64, and for Windows x86-64. A missing, mismatched or unsupported library disables the encoder. Only Linux x86-64 was executed here.

On Android, [the preview package](../../../rustApp/build.gradle.kts) checks the SHA-256 of `onnxruntime-android:1.23.2@aar` and includes only the CPU library for each supported ABI. The encoder asks the app linker for `libonnxruntime.so`. It accepts no Android path override. Keep the Microsoft runtime license and third-party notices with any distributed runtime.

## Offline checks

From the repository root, after preparing the locked Cargo dependencies, run

```bash
cargo test --offline --locked -p goldy-inference
cargo check --offline --locked -p goldy-inference --target aarch64-linux-android
cargo check --offline --locked -p goldy-inference --target x86_64-linux-android
GOLDY_ORT_JAR=/absolute/path/to/onnxruntime-1.23.2.jar bash rust/crates/inference/tests/replay.sh
```

The Linux replay accepts an existing `ORT_DYLIB_PATH` instead of the archive. Otherwise it checks the local archive, extracts just the native library in a temporary directory and removes it on exit. It needs FFmpeg with Flite, unzip and sha256sum. It generates synthetic speech in memory, enrolls three development settings, round-trips the profiles, calibrates wake and stop with separate takes, checks that rehearsal clears its WAV buffer, then exercises partial reads and mixed-speaker input. The expectations mirror the [Kotlin reference probes](../voice/tests/compare_android.sh), including a missed stop for `awb` at 1,440 samples (90 ms) within the frame. These probes measure software behavior on synthetic settings. They do not establish accuracy for human speakers, room acoustics, ages or hardware microphone paths.

### Compare the larger Android regression set

Use the same CPU library, FFmpeg build and Flite voices as the original JVM run. With the library selected as above, run both fixed groups independently.

```bash
GOLDY_REPLAY_SET=development bash rust/crates/inference/tests/replay.sh corpus
GOLDY_REPLAY_SET=held-out bash rust/crates/inference/tests/replay.sh corpus
```

This Rust harness uses the production encoder, enrollment, command, wake, Stop and segmentation code. It measures 20 clean commands per cohort, fixed variations, speaker changes and mixtures, ten frame offsets, setup completion and overall trigger rates. The output includes a digest of the ordered synthesized inputs. A mismatch fails the command. Compare only identical fixture digests. The Rust run also measures streaming Stop with both patterns loaded. These correlated synthetic settings have already been used for evaluation. Keep new tuning and independent human evaluation separate.
