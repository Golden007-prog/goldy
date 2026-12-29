#!/usr/bin/env bash
# Managed Linux or macOS setup. Uses the official rustup distribution, never executes curl output.
set -euo pipefail
cd "$(dirname "$0")/.."
export CARGO_HOME="${CARGO_HOME:-$HOME/.cargo}" RUSTUP_HOME="${RUSTUP_HOME:-$HOME/.rustup}"
export PATH="$CARGO_HOME/bin:$PATH"
if ! command -v rustup >/dev/null; then
    [[ "$(uname -sm)" == "Linux x86_64" ]] || { echo 'Install rustup for this host first.' >&2; exit 1; }
    mkdir -p build
    rustup_url=https://static.rust-lang.org/rustup/archive/1.29.4/x86_64-unknown-linux-gnu/rustup-init
    curl --proto '=https' -fsS --retry 2 "$rustup_url" -o build/rustup-init
    echo 'dd881cd289f588cae10e098b675fe77e2dc66cba7246a2ef2381f33a0f363c13  build/rustup-init' | sha256sum -c -
    chmod 700 build/rustup-init
    build/rustup-init -y --no-modify-path --profile minimal --default-toolchain 1.90.0
fi
rustup toolchain install 1.90.0 --profile minimal --component rustfmt,clippy --no-self-update
if [[ "$(uname)" == Darwin ]]; then
    rustup target add aarch64-apple-ios aarch64-apple-ios-sim
else
    rustup target add aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android wasm32-unknown-unknown
    if [[ ! -r "$ANDROID_HOME/ndk/27.2.12479018/source.properties" ]]; then
        "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$ANDROID_HOME" 'ndk;27.2.12479018'
    fi
fi
rustc --version
cargo --version
cargo fetch --locked
