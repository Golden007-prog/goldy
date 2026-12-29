#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export PATH="${CARGO_HOME:-$HOME/.cargo}/bin:$PATH"
case "${PLATFORM_NAME:?Invoke via Xcode}" in
    iphoneos) target=aarch64-apple-ios ;;
    iphonesimulator) target=aarch64-apple-ios-sim ;;
    *) echo "Only iOS device and simulator targets are supported." >&2; exit 1 ;;
esac
if [[ "${ARCHS:-arm64}" != arm64 ]]; then
    echo 'Goldy requires an ARM64 iPhone or Apple Silicon simulator.' >&2
    exit 1
fi
: "${BUILT_PRODUCTS_DIR:?Missing Xcode products directory}"
export IPHONEOS_DEPLOYMENT_TARGET="${IPHONEOS_DEPLOYMENT_TARGET:-16.2}"
# Cargo's build scripts and proc macros are macOS executables, even when
# Xcode exports an iOS SDKROOT. Give just the host linker the macOS sysroot.
# Rust selects the device/simulator SDK from the explicit --target below.
(
    unset SDKROOT SDK_DIR SDK_NAME PLATFORM_NAME PLATFORM_DIR EFFECTIVE_PLATFORM_NAME
    unset CC CXX LD AR CFLAGS CXXFLAGS LDFLAGS LIBRARY_PATH
    mac_sdk=$(xcrun --sdk macosx --show-sdk-path)
    test -f "$mac_sdk/usr/lib/libSystem.tbd"
    export GOLDY_MAC_SDK="$mac_sdk"
    export CARGO_TARGET_AARCH64_APPLE_DARWIN_LINKER="$PWD/tools/rust-host-linker.sh"
    export CARGO_TARGET_X86_64_APPLE_DARWIN_LINKER="$PWD/tools/rust-host-linker.sh"
    cargo rustc -p goldy-ffi --lib --crate-type staticlib --profile mobile --locked --target "$target"
)
library="${CARGO_TARGET_DIR:-target}/$target/mobile/libgoldy_ffi.a"
test -s "$library"
# Read only Goldy's Mach-O objects. Older Apple LLVM tools may fail when
# asked to interpret the newer compiler's entire Rust standard library archive.
work=$(mktemp -d "${TEMP_DIR:-${TMPDIR:-/tmp}}/goldy-ffi.XXXXXXXX")
trap 'rm -f "$work/members" "$work/goldy.o" "$work/symbols"; rmdir "$work"' EXIT
xcrun ar -t "$library" | grep -E '^goldy_ffi-[[:alnum:]_.-]+\.o$' > "$work/members"
while IFS= read -r member; do
    xcrun ar -p "$library" "$member" > "$work/goldy.o"
    xcrun lipo "$work/goldy.o" -verify_arch arm64
    xcrun nm -gUj "$work/goldy.o" >> "$work/symbols"
done < "$work/members"
grep -Fx '_goldy_dispatch' "$work/symbols" >/dev/null || {
    echo 'The Rust archive does not export goldy_dispatch.' >&2
    exit 1
}
grep -Fx '_goldy_microphone_check' "$work/symbols" >/dev/null || {
    echo 'The Rust archive does not export goldy_microphone_check.' >&2
    exit 1
}
mkdir -p "$BUILT_PRODUCTS_DIR/goldy-rust"
cp "$library" "$BUILT_PRODUCTS_DIR/goldy-rust/"
