#!/usr/bin/env bash
# Offline Linux replay. Supply either the exact trusted DSO or the local Maven jar
# already cached by tools/replay-speakers.sh. This test does not run Java.
set -euo pipefail
cd "$(dirname "$0")/../../../.."
if [[ -z ${ORT_DYLIB_PATH:-} ]]; then
    archive=${GOLDY_ORT_JAR:-${GOLDY_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/goldy}/speaker-replay/onnxruntime-1.23.2.jar}
    echo "e0ab4a1af57d2da09097202f2dfd691e390c82e81183314788ccde4cf7c3cc38  $archive" | sha256sum -c -
    case "$(uname -sm)" in
        "Linux x86_64") platform=linux-x64 ;;
        "Linux aarch64") platform=linux-aarch64 ;;
        *) echo "Set ORT_DYLIB_PATH to the trusted runtime for your host." >&2; exit 1 ;;
    esac
    # A fresh private directory prevents accidental writes into a shared library.
    mkdir -p rust/crates/inference/scratch
    work=$(mktemp -d "$PWD/rust/crates/inference/scratch/model.XXXXXXXX")
    export ORT_DYLIB_PATH="$work/libonnxruntime.so"
    trap 'rm -f -- "$work/libonnxruntime.so"; rmdir -- "$work"' EXIT
    unzip -p "$archive" "ai/onnxruntime/native/$platform/libonnxruntime.so" > "$ORT_DYLIB_PATH"
fi
ffmpeg -hide_banner -filters 2>/dev/null | grep -w flite
case "${1:-offline}" in
    offline|corpus) example=${1:-offline} ;;
    *) echo 'Choose offline or corpus.' >&2; exit 2 ;;
esac
cargo run --offline --locked -p goldy-inference --profile mobile --example "$example"
