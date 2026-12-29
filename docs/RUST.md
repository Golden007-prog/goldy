# Goldy in Rust

This branch adds a Rust workspace and integrates it with the existing Android and iOS targets. Use the [native Android release candidate](https://github.com/Golden007-prog/goldy/pull/1) as the migration baseline. The installed product and the standalone Rust preview have different scopes. This branch is for review, with no production promotion.

See the [5.6.0 review instructions](GOLDY_5_6.md) for Google sign-in and the two different Rust packages.

## Run the Rust project

Use Rust 1.90.0 and the checked-in lockfile. On Linux the graphics client needs an X11 or Wayland desktop with OpenGL. The CLI, HTTP server, tests and software frame renderer work without a display. No mobile SDK or service account is required for the following commands.

```bash
rustup toolchain install 1.90.0 --profile minimal --component rustfmt,clippy
cargo fetch --locked
cargo test --locked --workspace
cargo run --locked -p goldy-cli -- ask "What time it is?"
cargo run --locked -p goldy-cli -- practice
cargo run --locked -p goldy-app
cargo run --locked -p goldy-server
```

The default clock in the CLI is UTC. For India use `GOLDY_UTC_OFFSET_MINUTES=330`. In the Rust UI open **Settings** and set the minute offset. Desktop sessions stay in memory unless `GOLDY_DATA_DIR` points to a private directory and you choose **Save on this device**. The standalone Android preview uses its own app directory. Saved progress belongs to the local profile. Loading a snapshot cannot rearm a microphone, restore a cursor target or grant Direct control.

For a headless rendering check run `GOLDY_SCREENSHOTS="$PWD/build/rust-frames" cargo test --locked -p goldy-app --lib`. The runner rasterizes the actual egui triangle meshes on the CPU. These PNGs are host renders, not captures of a connected device. Font coverage in the Rust UI depends on installed platform fonts. Complex script shaping, Android keyboard behavior, accessibility delivery and real window placement need device verification.

## Components

| Crate | Behavior | Boundaries |
| --- | --- | --- |
| `goldy-voice` | PCM16/WAV, segmenter, wake1–3, enrollment, short wake and stop, command windows, overlap checks, private rehearsal and queue | Calls a supplied 192-dimensional encoder. No provider or enrollment side effects in rehearsal. See [model comparison](../rust/crates/voice/README.md). |
| `goldy-inference` | On-device ReDimNet2 B2 CPU inference from the original verified model | Loads the pinned ONNX Runtime locally. No hosted inference or provider key. |
| `goldy-cursor` | Local grammar, account options, screen selection, directions, numbered choices, grid, safety, action evidence, drafts and sample exercises | The public replay uses synthetic targets. The native adapter must re-read the real target and obtain fresh permission before an effect. |
| `goldy-assistant` | Local safety, clocks, arithmetic and offline calculators, account state, seven goals, week planning, drafts, practice, language and catalog search | Actions are proposals. Only a platform with permission can operate the phone. Catalog rows and preset combinations are data, not unique capabilities. |
| `goldy-account` | Browser PKCE, identity checks and session renewal | Public project credentials only. Encrypted device state. No audio or device actions. |
| `goldy-core` | Account snapshots, commands, protocol, local draft edits and short-lived voice receipts | Refuses cross-account restore, unknown fields and untrusted flags claiming voice authorization. |
| `goldy-ffi` | C ABI, Java Native Interface and WebAssembly bytes | Caller-owned buffers with explicit lengths. No long-lived raw audio handles. |
| `goldy-app` | Native Rust graphics client on Linux and Android NativeActivity | Local Home, Goals, Voice settings, practice, drafts and study. The standalone APK offers an optional foreground-only microphone for private voice checks. Use the connected package for Google sign-in. The integrated host provides hands-free actions and external control. |
| `goldy-cli` | Offline commands, practice replay, catalogs and JSON stdin | No external effect executor. |
| `goldy-server` | Installer, association and callback routes, local API, request validation and optional authenticated Supabase relay | Listens only on loopback. Never accepts test recordings for forwarding. Existing hosted auth, quota, SQL and provider integrations remain in place. |

## Android

A Linux host needs JDK 17, licensed Android SDK 35 with Build Tools 34.0.0 and 35.0.0, Android NDK r27c and Gradle 8.12. `tools/cloud-setup.sh` and `tools/cloud-verify.sh` include the Rust build and the existing mobile, database and portal checks. The Rust-specific commands are:

```bash
bash tools/rust-setup.sh
gradle -PgoldyCloud :rustApp:assembleConnected :rustApp:assembleDebug :androidApp:assembleDebug :androidApp:assemblePreview --no-daemon --max-workers=2
bash tools/rust-verify.sh
```

- `rustApp` is the independently installable Rust preview. It uses Android's built-in NativeActivity and a Rust renderer, with ARM64 and x86-64 support. It has its own package, no release variant and no access to the signed app's account or recordings.
- `androidApp` retains the production package, existing Compose screens and Android permission, accessibility, microphone, camera, notification and ONNX owners. Its packaged Rust library is built for ARM64, ARMv7, x86 and x86-64. The Android host supplies filtered state to the Rust cursor policy and vetoes mismatches. It passes voice samples directly to Rust and embeddings back through a scoped local callback. The short wake and stop results do not authorize command audio. Local command preflight and supported stateless answers go through Rust.
- The release verifier and protected signing process remain independent of the preview app. `tools/check_rust_apks.py` inspects packaged ELF architecture, exported entry points and 16 KiB alignment for the Rust libraries. Run the [existing release steps](GOLDY_RELEASE.md) only after all review and environment gates pass.

## Private checks in the Rust preview

Open **Voice → My voice**. Use **Allow microphone** yourself, then choose **Record my reading** for a 12-second reading. The local profile is kept only for the current process. It is never included in the serialized settings. Use **Test voice** to check a command. **Teach wake** requires two separate accepted takes before **Test wake** becomes available. The preview cannot activate a control from a rehearsal. It has no Internet permission or microphone service. Stop, moving away from Voice or losing focus cancels an active trial. Choose **Forget this voice match** to remove the temporary profile.

The preview packages the native ONNX Runtime CPU library from Microsoft's checksum-pinned Android 1.23.2 archive. The Android app uses the trusted package library namespace. On supported desktops, set `ORT_DYLIB_PATH` to an absolute path to the corresponding 1.23.2 CPU library extracted from the desktop JAR referenced in `tools/replay-speakers.sh`. The encoder verifies the library against a pinned architecture-specific digest before loading. Use only your own previously recorded 16 kHz mono PCM16 WAVs for the following optional command. This creates a temporary local match, displays one verdict and exits.

```bash
cargo run --locked -p goldy-cli -- check-voice --temporary-enrollment READING.wav CHECK.wav
```

The reading must last 8–15 seconds. Use a different test clip of at most nine seconds. No recording, voice profile or transcript is saved by this command. Desktop graphics, real Android audio input and the full screen-control integration are separate checks.

## Apple platforms

The XcodeGen app calls the C ABI from Swift for local preflight and deterministic answers. The build phase links a static Rust library for ARM64 iPhone or simulator. On macOS install both Rust targets with `tools/rust-setup.sh` and use `.github/workflows/check-ios.yml`. Linux can cross-compile a static archive with `cargo rustc --locked -p goldy-ffi --lib --crate-type staticlib --target aarch64-apple-ios --profile mobile`. This does not link Swift or validate Apple entitlements.

## Local API

The server binds to `127.0.0.1:3091` unless `GOLDY_PORT` selects another local port. Use `GET /health` or send a JSON operation to `POST /api/local`. The same protocol works with `goldy-cli json`, `rust/goldy.h`, the Android bridge and `rust/edge/runtime.mjs`. Example:

```bash
printf '%s' '{"op":"practice","owner":"demo","commands":["Point to Search","The second one","No, the one above","Tap it"]}' | cargo run -q --locked -p goldy-cli -- json
```

The ordinary server has no upstream access. Explicit `--existing-backend` allows a narrowly validated request with a user bearer to the configured Goldy project. It accepts no arbitrary destinations or credentials in a body. The app's hosted Supabase functions and Vercel deployment are not replaced. The Rust server has no right to authenticate accounts, issue quota approvals, sign APKs or perform device actions.

## Standalone source distribution

To build a source ZIP containing the Rust edition and its Android preview without the old mobile projects, run these commands from the full repository. The exporter reads the committed HEAD only and requires a new output path. It retains the native model, licenses, static web assets and 490 data rows for service parity. It leaves the production signing pipeline in the full repository.

```bash
python3 -B tools/export_goldy_rust.py Goldy-Rust.zip
unzip -q Goldy-Rust.zip -d review
cd review/Goldy
cargo test --locked --workspace
gradle :rustApp:assembleConnected :rustApp:assembleDebug --no-daemon --max-workers=2
```

The Android preview opens an Android EditText from Rust for each input field. It keeps the result as an unsent draft. Recording starts only once the audio source is ready. Android uses the system time zone per request unless you explicitly override it in Settings.
