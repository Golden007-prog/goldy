#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export PATH="${CARGO_HOME:-$HOME/.cargo}/bin:$PATH"
export CARGO_NET_OFFLINE=true
cargo fmt --all -- --check
cargo clippy --locked --workspace --all-targets -- -D warnings
cargo test --workspace --locked --no-fail-fast
cargo build --locked --workspace
cargo build --locked --target wasm32-unknown-unknown --profile mobile --lib -p goldy-ffi
cargo run --locked -q -p goldy-cli -- practice
python3 -B tools/check_rust_bindings.py
python3 -B tools/export_exercises.py
node tools/check_exercises.mjs
if [[ -f build/cloud-env.sh ]]; then source build/cloud-env.sh; fi
gradle :rustApp:assembleDebug :rustApp:lintDebug :rustApp:assembleConnected :rustApp:lintConnected -PgoldyCloud --offline --no-daemon --max-workers=2

python3 -B tools/check_rust_apks.py

python3 -B tools/test_login_apks.py
python3 -B tools/check_login_apks.py
