# Goldy · Rust edition

This standalone edition comes from the [Goldy repository](https://github.com/Golden007-prog/goldy). It contains the nine Rust crates, local model and license, native Android preview, catalogs, static installer assets and test data. No Kotlin, Swift or TypeScript applications are needed.

## Start on a computer

Install Rust 1.90.0 through rustup with the rustfmt and Clippy components. Use a Linux desktop with X11 or Wayland and OpenGL for the native window. The other commands work without a display.

```sh
cargo fetch --locked
cargo test --workspace --locked
cargo run --locked -p goldy-cli -- ask "20 km in miles"
cargo run --locked -p goldy-cli -- practice
cargo run --locked -p goldy-app
```

For the local installer and JSON API, run `cargo run --locked -p goldy-server` and open http://127.0.0.1:3091/health. It binds only to loopback. The default has no upstream provider. See [service boundaries](docs/RUST_SERVICES.md). Keep the checkout in place while running it. The CLI defaults to UTC. For India use `GOLDY_UTC_OFFSET_MINUTES=330`. See [local voice inference](rust/crates/inference/README.md) for the optional CPU runtime. No personal audio is included.

## Build the Android app

Use Linux, JDK 17, Gradle 8.12, Python 3 and a licensed Android SDK at `ANDROID_HOME` with platform 35, build tools 34.0.0 and 35.0.0 and NDK 27.2.12479018. Android's Gradle DSL and the Python build adapter only package Rust and native dependencies. No Kotlin compiler plugin, Android Java sources, Deno, Supabase session, signing service or workstation checkout is required.

```sh
rustup target add aarch64-linux-android x86_64-linux-android
gradle :rustApp:assembleDebug :rustApp:lintDebug --max-workers=2 --no-daemon
```

The result at `rustApp/build/outputs/apk/debug/rustApp-debug.apk` is a debug-only preview with a different package ID. It cannot update the signed Goldy app. It supports ARM64 and x86-64, uses Android NativeActivity and has no Internet permission. Try Home, Goals, Voice and Cursor practice. Microphone access is optional. Recordings for the setup coach are local and the voice match is temporary. Practice targets are examples inside Goldy.

## Scope

This edition includes the Rust product code, without the production Kotlin and Swift hosts or remote TypeScript functions. Existing Android accessibility effects, background listening, account sign-in, provider calls, iOS app, production signing, command parity with the previous JVM and catalog import require the full repository. The two files under fixtures hold document identifiers and routine rows exported from those service catalogs for the offline contract tests. The service test paths are adjusted to read those fixtures. The static web installer still uses its HTML, CSS and browser JavaScript. The full repository retains the original Android and Apple hosts, protected release process, and deployment history. This preview is for local review only.
