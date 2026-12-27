#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export PATH="${CARGO_HOME:-$HOME/.cargo}/bin:$PATH"
case "${PLATFORM_NAME:?Invoke via Xcode}" in
    iphoneos) target=aarch64-apple-ios ;;
    iphonesimulator) target=aarch64-apple-ios-sim ;;
    *) echo "Only iOS device and simulator targets are supported." >&2; exit 1 ;;
esac
export IPHONEOS_DEPLOYMENT_TARGET=16.2
cargo rustc -p goldy-ffi --lib --crate-type staticlib --profile mobile --locked --target "$target"
mkdir -p "$BUILT_PRODUCTS_DIR/goldy-rust"
cp "${CARGO_TARGET_DIR:-target}/$target/mobile/libgoldy_ffi.a" "$BUILT_PRODUCTS_DIR/goldy-rust/"
