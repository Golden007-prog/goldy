#!/usr/bin/env bash
# Offline parity test. Set GOLDY_KOTLIN_BUILD to the root of a previously built checkout.
set -euo pipefail
cd "$(dirname "$0")/../../../.."
cache=${GOLDY_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/goldy}/speaker-replay
kt=${GOLDY_KOTLIN_BUILD:-$PWD}
classes="$kt/androidApp/build/tmp/kotlin-classes/debug:$kt/shared/build/intermediates/runtime_library_classes_dir/debug/bundleLibRuntimeToDirDebug"
export GOLDY_VOICE_MODEL="$PWD/androidApp/src/main/assets/speaker/redimnet2_b2.onnx"
echo "a499fc718847e33ac03fba276110362695fbdb2d98b9caf4d555e7da05fb75d0  $GOLDY_VOICE_MODEL" | sha256sum -c -
echo "e0ab4a1af57d2da09097202f2dfd691e390c82e81183314788ccde4cf7c3cc38  $cache/onnxruntime-1.23.2.jar" | sha256sum -c -
echo "d6f91b7b0f306cca299fec74fb7c34e4874d6f5ec5b925a0b4de21901e119c3f  $cache/kotlin-stdlib-2.1.0.jar" | sha256sum -c -
export GOLDY_VOICE_TMP
mkdir -p rust/crates/voice/scratch
GOLDY_VOICE_TMP=$(mktemp -d "$PWD/rust/crates/voice/scratch/parity.XXXXXXXX")
export GOLDY_VOICE_CLASSPATH="$GOLDY_VOICE_TMP:$classes:$cache/onnxruntime-1.23.2.jar:$cache/kotlin-stdlib-2.1.0.jar"
javac --release 17 -cp "$GOLDY_VOICE_CLASSPATH" -d "$GOLDY_VOICE_TMP" \
    tools/SpeakerReplay.java rust/crates/voice/tests/jvm/{GoldyRust,VoiceReference}.java
cargo run --offline --locked -p goldy-voice --profile mobile --example android_parity
