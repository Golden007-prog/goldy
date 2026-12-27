#!/usr/bin/env bash
# Optional Linux/JDK17 evaluation. Run after assembling debug. All speech is generated in memory.
set -euo pipefail
cd "$(dirname "$0")/.."
ffmpeg -hide_banner -filters 2>/dev/null | grep -w flite
cache=${GOLDY_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/goldy}/speaker-replay
mkdir -p "$cache"
dependency() {
    local path="$cache/${1##*/}"
    if [[ ! -f "$path" ]]; then
        curl --proto '=https' --proto-redir '=https' -fsSL --retry 3 "https://repo.maven.apache.org/maven2/$1" -o "$path.part"
        echo "$2  $path.part" | sha256sum -c -
        mv "$path.part" "$path"
    fi
    echo "$2  $path" | sha256sum -c -
}
dependency com/microsoft/onnxruntime/onnxruntime/1.23.2/onnxruntime-1.23.2.jar \
    e0ab4a1af57d2da09097202f2dfd691e390c82e81183314788ccde4cf7c3cc38
dependency org/jetbrains/kotlin/kotlin-stdlib/2.1.0/kotlin-stdlib-2.1.0.jar \
    d6f91b7b0f306cca299fec74fb7c34e4874d6f5ec5b925a0b4de21901e119c3f
model=androidApp/src/main/assets/speaker/redimnet2_b2.onnx
echo "a499fc718847e33ac03fba276110362695fbdb2d98b9caf4d555e7da05fb75d0  $model" | sha256sum -c -
classes=androidApp/build/tmp/kotlin-classes/debug:shared/build/intermediates/runtime_library_classes_dir/debug/bundleLibRuntimeToDirDebug
java -cp "$classes:$cache/onnxruntime-1.23.2.jar:$cache/kotlin-stdlib-2.1.0.jar" tools/SpeakerReplay.java "$model"
