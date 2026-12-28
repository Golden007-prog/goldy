#!/usr/bin/env bash
# Linux host only. This is deliberately outside the application and all Gradle source sets.
set -euo pipefail
cd "$(dirname "$0")/../../../../.."
: "${ORT_DYLIB_PATH:?Set ORT_DYLIB_PATH to the pinned CPU runtime. See rust/crates/inference/README.md}"
case "${1:-}" in
    development|comparison) ;;
    *) echo "Choose development or comparison." >&2; exit 2 ;;
esac
export CARGO_NET_OFFLINE=true
ffmpeg -hide_banner -filters 2>/dev/null | grep -w flite
ffmpeg -version | sed -n '1p'
# goldy-inference already depends on goldy-voice. Select the precise artifacts
# from this locked build to avoid a new reverse dependency or extra lock file.
cargo build --offline --locked -p goldy-inference --profile mobile --message-format=json |
    python3 -B -c '
import json, subprocess, sys, tempfile
from pathlib import Path

required = ("goldy_voice", "goldy_inference", "sha2", "zeroize")
libs = {}
for line in sys.stdin:
    event = json.loads(line)
    if event["reason"] == "compiler-message":
        print(event["message"].get("rendered",""), file=sys.stderr)
    if event["reason"] != "compiler-artifact":
        continue
    name = event["target"]["name"]
    if name in required:
        libs[name] = next(Path(p) for p in event["filenames"] if p.endswith(".rlib"))
target = libs["goldy_voice"].parent
with tempfile.TemporaryDirectory(prefix="voice-evaluation-", dir=target) as work:
    exe = Path(work) / "recheck"
    cmd = ["rustc", "--edition=2024", "-Dwarnings", "-Copt-level=1",
           "-L", f"dependency={target}", "-o", str(exe)]
    for key in required:
        cmd.extend(["--extern", f"{key}={libs[key]}"])
    subprocess.run(cmd + ["rust/crates/voice/tests/recheck/replay.rs"], check=True)
    subprocess.run([str(exe), sys.argv[1]], check=True)
' "$1"
