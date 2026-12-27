#!/usr/bin/env bash
# Optional API 35 host render. Run after cloud-setup. Never add Robolectric to the application.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -r build/cloud-env.sh ]]; then source build/cloud-env.sh; fi
mkdir -p build
run=$(mktemp -d "$PWD/build/fixture-host.XXXXXXXX")
echo "Fixture evidence $run/output"
cp tools/fixture-host/{build.gradle,settings.gradle,gradle.properties} "$run/"
mkdir -p "$run"/{src,tmp,home/.android,output,deps}
cp -R cursorFixture/src/main tools/fixture-host/src/test "$run/src/"
(
    cd "$run/src/main"
    find . -type f -print0 | sort -z | xargs -0 sha256sum
) > "$run/output/source.sha256"
cache=${GOLDY_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/goldy}/fixture-host
mkdir -p "$cache"
jar=android-all-instrumented-15-robolectric-12650502-i7.jar
digest=33c2d7cc4186d4605269d5d411fa1818972c5b30a9f70bfbbd3d430b076af52f
if [[ ! -f "$cache/$jar" ]]; then
    curl --proto '=https' -fsS --max-time 240 --retry 2 \
        "https://repo.maven.apache.org/maven2/org/robolectric/android-all-instrumented/15-robolectric-12650502-i7/$jar" \
        -o "$cache/$jar.part"
    echo "$digest  $cache/$jar.part" | sha256sum -c -
    mv "$cache/$jar.part" "$cache/$jar"
fi
cp "$cache/$jar" "$run/deps/$jar"
echo "$digest  $run/deps/$jar" | sha256sum -c -
# Minimal standalone checkout. No assistant app, deployment configuration or signing inputs.
gradle -p "$run" testDebugUnitTest --no-daemon --max-workers=1 "$@"
diff -rq cursorFixture/src/main "$run/src/main"
