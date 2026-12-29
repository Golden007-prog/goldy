#!/usr/bin/env bash
# A macOS build script cannot link against the iOS libSystem stub.
set -euo pipefail
export SDKROOT="${GOLDY_MAC_SDK:?Expected the macOS SDK path}"
exec xcrun --sdk macosx clang "$@" -isysroot "$SDKROOT"
