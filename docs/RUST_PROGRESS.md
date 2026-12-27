# Goldy Rust · review checkpoint

The Rust changes are stacked in [PR #2](https://github.com/Golden007-prog/goldy/pull/2) on [PR #1](https://github.com/Golden007-prog/goldy/pull/1). Start with [building the Rust project](RUST.md). The proposed version remains 5.5.0 build 17. Only build 16 is published. No protected keystore was available or needed for development.

## What runs

- `cargo run -p goldy-app` runs the desktop UI, `cargo run -p goldy-cli -- practice` runs the local cursor example and `cargo run -p goldy-server` serves loopback HTTP. The workspace is independent of the Kotlin compiler for these commands. `rustApp` packages the native Rust UI in a separate Android debug app.
- The full Android app calls Rust from its recording thread for 16 kHz segmentation and paired pattern checks, uses the owner verification and enrollment entry points through JNI, and runs local preflight and stateless answers in Rust. Rust selects cursor steps from filtered screen state. The Android adapter retains a second safety veto, fresh-node checks, drawing and effect execution. Prior wake formats and saved profile fields remain readable.
- The iOS host has a Swift adapter and a build phase for the Rust archive. Both Apple ARM64 static library targets cross-compiled on Linux. The linked iOS app, simulator and entitlements require macOS verification.
- [Service contracts](RUST_SERVICES.md) explain the offline validators and the three goal endpoints eligible for the optional authenticated relay. The current remote services have not been redeployed. The provider, identity and quota boundaries are intentionally retained.
- The port includes an offline [Rust encoder](../rust/crates/inference/README.md). The separate Android preview requests the microphone only for explicit local setup and checks. It has no Internet permission. It never shares the signed app’s voice or account files.

## Verification scope

Run `bash tools/cloud-setup.sh` followed by `bash tools/cloud-verify.sh`. A full host run of the nine-crate workspace passed 187 tests, with zero failed or ignored tests. The Rust tests include real CPU-rendered UI frames, synthetic PCM, malformed input, cancellation, per-turn receipt identity, 10,000 sensitive command cases, cursor adversarial cases, all 524,288 indexed calculator inputs and offline service contracts. These are overlapping forms of coverage. Preset and fuzz loop counts are not test counts.

The first rendering run showed an undersized navigation target and a first-frame selection failure. Reserving a stable bottom-panel height and measuring the actual controls fixed both. An earlier interleaved build saw new Rust tests before the matching source module. Rechecking the stable workspace passed. A review identified a cross-session receipt collision and a pending JVM exception after a model callback. Receipts now belong to one allocation per request. The JNI regression uses a throwing encoder under JVM CheckJNI. Ten command-protocol cases matched through C, JNI and WebAssembly. The binding check also covers partial reads, playback interruption, missing profiles and untrusted flags.

The [Rust voice parity harness](../rust/crates/voice/README.md) matched the Kotlin speaker decisions on 30 probes each for command, wake and stop. The separate Rust CPU run reproduced 30/30 streaming wakes and 29/30 stops across three synthetic settings. The `awb` stop missed at a 90 ms offset. The [larger development replay](GOLDY_5_5_VOICE.md) documents accepted overlaps in the native baseline. Neither replay measures the owner or older people in a shared room. No live microphone, camera, external app, phone call or hardware timing claim follows.

## Open work

The repository still includes Kotlin/Compose and Swift screens and platform integrations, TypeScript provider endpoints, SQL migrations, static web assets and release tooling. The standalone Rust app is a local preview. It does not replace Google sign-in, background listening, Android Accessibility, call handling, CameraX, appointment delivery, online cloning or the live provider paths. Do not use this preview as a signed update. Keep the [release holds](GOLDY_RELEASE.md) and the [cursor restrictions](GOLDY_ANDROID_CURSOR.md) in place.

Continue from the latest head of PR #2. Run the Linux scripts and inspect fresh reports and both Android packages. First verify the Rust NativeActivity permission dialog, foreground cancellation and stop timing on an approved isolated Android runner. Exercise the independent two-Search app, including the clipped-row correction and a target changing to Pay during transcription. Complete the remaining native adapters one at a time with equivalent host tests. Keep existing supported actions available and do not publish until approvals, independent signing pins and all applicable release gates are verified.
