#!/usr/bin/env bash
# Keep suites independent. Always return nonzero if any command failed.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -r build/cloud-env.sh ]]; then source build/cloud-env.sh; fi
out=$(mktemp -d "$PWD/build/verify.XXXXXXXX")
echo "Evidence directory $out"
result=0
run_check() {
    local name=$1 code=0
    shift
    "$@" 2>&1 | tee "$out/$name.log" || code=$?
    printf '%s %s\n' "$name" "$code" | tee -a "$out/exits"
    if (( code )); then result=1; fi
}
export PATH="${CARGO_HOME:-$HOME/.cargo}/bin:$PATH"
run_check status git status --short
run_check head git rev-parse HEAD
run_check java java -version
run_check version gradle --version
run_check deno deno --version
run_check audit python3 -B tools/verify_goldy_audits.py
flags=(-PgoldyCloud --offline --no-daemon --max-workers=2 --continue)
# Never let reports from the setup build or an earlier test run count as current results.
touch "$out/gradle.started"
run_check gradle gradle :shared:testDebugUnitTest --rerun :androidApp:testDebugUnitTest --rerun \
    :cursorFixture:testDebugUnitTest --rerun :androidApp:assembleDebug :cursorFixture:assembleDebug "${flags[@]}"
run_check capture python3 -B tools/test_report.py "$out" --fixture --capture
edge=(supabase/functions/{skydive-router,media-doc-worker,book-page-reader,voice-practice,goal-starter,goal-practice,goal-companion})
export NO_COLOR=1
run_check edge deno test --cached-only --frozen --node-modules-dir=none --junit-path="$out/edge.xml" "${edge[@]}"
run_check report python3 -B tools/test_report.py "$out" --fixture
run_check types deno check --cached-only --frozen --node-modules-dir=none supabase/functions/*/index.ts
run_check android gradle :androidApp:assembleReview :androidApp:lintReview :androidApp:lintDebug :shared:lintDebug :androidApp:assemblePreview \
    :androidApp:assembleDebugAndroidTest :cursorFixture:lintDebug :cursorFixture:assembleDebugAndroidTest "${flags[@]}"
run_check contracts python3 -B tools/check_offline_contracts.py --postgres
run_check portal node --input-type=module --check < vercel-portal/api/og.js
run_check config python3 -B tools/goldy_release.py check
run_check negative python3 -B tools/test_goldy_release.py
run_check preview python3 -B tools/goldy_release.py preview androidApp/build/outputs/apk/preview/androidApp-preview-unsigned.apk
run_check rust bash tools/rust-verify.sh
run_check diff git diff --check
cat "$out/exits"
exit "$result"
