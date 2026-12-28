#!/usr/bin/env bash
# Bootstrap an unprivileged Linux checkout with a licensed SDK.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ "$(uname -sm)" == "Linux x86_64" ]] || { echo 'Expected Linux x86_64' >&2; exit 1; }
for tool in curl unzip tar sha256sum sha512sum java javac python3 node git; do
    command -v "$tool" >/dev/null || { echo "Missing $tool" >&2; exit 1; }
done
javac -version 2>&1 | grep -E '^javac 17\.'
node -e 'if (+process.versions.node.split(".")[0] < 22) throw Error("Use Node 22 or newer")'
python3 --version
node --version
: "${ANDROID_HOME:?Set ANDROID_HOME to your licensed Android SDK}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/build-tools/35.0.0:$PATH"
if [[ ! -f "$ANDROID_HOME/platforms/android-35/android.jar" ||
      ! -x "$ANDROID_HOME/build-tools/35.0.0/apksigner" || ! -x "$ANDROID_HOME/build-tools/34.0.0/aapt2" ]]; then
    sdkmanager --sdk_root="$ANDROID_HOME" 'platforms;android-35' 'build-tools;35.0.0' 'build-tools;34.0.0'
fi
grep 'Pkg.Revision' "$ANDROID_HOME"/{platforms/android-35,build-tools/{34.0.0,35.0.0}}/source.properties
cache=${GOLDY_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/goldy}
mkdir -p "$cache" build/cloud-tools
cache=$(cd "$cache" && pwd)
fetch() {
    local url=$1 archive=$2 digest=$3 cmd=$4
    if [[ ! -f "$archive" ]]; then
        curl --proto '=https' --proto-redir '=https' -fsSL --retry 3 "$url" -o "$archive.part"
        echo "$digest  $archive.part" | "$cmd" -c -
        mv "$archive.part" "$archive"
    fi
    echo "$digest  $archive" | "$cmd" -c -
}
gradle_zip=${GOLDY_GRADLE_ZIP:-$cache/gradle-8.12-bin.zip}
fetch https://services.gradle.org/distributions/gradle-8.12-bin.zip "$gradle_zip" \
    7a00d51fb93147819aab76024feece20b6b84e420694101f276be952e08bef03 sha256sum
deno_archive=$cache/deno-2.9.10-linux-x64.tgz
fetch https://registry.npmjs.org/@deno/linux-x64-glibc/-/linux-x64-glibc-2.9.10.tgz "$deno_archive" \
    4dbd7e331b86acf4f74fb13eb621b40bd5bf85b81a933bdb9091c8f713c45a599a7ce0e8f12fb71521f1a4041cad71baeff302a53a41d9347a2f27b5c53f52ff sha512sum
bin=$PWD/build/cloud-tools
unzip -qo "$gradle_zip" -d "$bin"
tar -xzf "$deno_archive" -C "$bin" --strip-components=1 package/deno
export PATH="$bin/gradle-8.12/bin:$bin:$PATH"
export DENO_DIR=${DENO_DIR:-$cache/deno-2.9.10}
export DENO_NO_PACKAGE_JSON=1
# Persist only tool paths. Never serialize runner credentials.
{
    printf 'export PATH=%q:$PATH\n' "$bin/gradle-8.12/bin:$bin:$ANDROID_HOME/build-tools/35.0.0"
    printf 'export ANDROID_SDK_ROOT=%q DENO_DIR=%q DENO_NO_PACKAGE_JSON=1\n' "$ANDROID_HOME" "$DENO_DIR"
} > build/cloud-env.sh
gradle --version
deno --version
edge=(supabase/functions/{skydive-router,media-doc-worker,book-page-reader,voice-practice,goal-starter,goal-practice,goal-companion})
deno test --no-run --frozen --node-modules-dir=none "${edge[@]}"
deno check --frozen --node-modules-dir=none supabase/functions/*/index.ts
python3 -B tools/check_offline_contracts.py --prepare-postgres
export PATH="${CARGO_HOME:-$HOME/.cargo}/bin:$PATH"
bash tools/rust-setup.sh
# Resolve compiler, test, packaging and lint dependencies during authorized setup.
gradle -PgoldyCloud :rustApp:assembleDebug :rustApp:lintDebug :rustApp:assembleConnected :rustApp:lintConnected :shared:testDebugUnitTest :androidApp:testDebugUnitTest \
    :androidApp:assembleDebug :androidApp:assembleReview :androidApp:lintReview :androidApp:assemblePreview :androidApp:assembleDebugAndroidTest \
    :cursorFixture:assembleDebug :cursorFixture:assembleDebugAndroidTest :cursorFixture:testDebugUnitTest :cursorFixture:lintDebug \
    :androidApp:lintDebug :shared:lintDebug --continue --no-daemon --max-workers=2
