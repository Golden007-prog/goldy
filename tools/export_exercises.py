"""Bundle a Goldy Wasm build into one offline, network-free practice page."""

import argparse
import base64
import hashlib
import os
from pathlib import Path
import re
import tempfile


ROOT = Path(__file__).resolve().parents[1]
EDGE = ROOT / "rust/edge"


def encode(data):
    return base64.b64encode(data).decode("ascii")


def bundle(wasm, destination):
    if destination.suffix.lower() != ".html":
        raise SystemExit("Choose an .html output file.")
    module = wasm.read_bytes()
    if not module.startswith(b"\0asm\x01\0\0\0") or len(module) > 32 * 1024 * 1024:
        raise SystemExit("Expected Goldy's WebAssembly 1.0 module.")
    if any(name not in module for name in (b"goldy_dispatch", b"goldy_free", b"goldy_alloc")):
        raise SystemExit("This module is missing Goldy's byte interface.")
    if b"exercise_step" not in module or b"exercises" not in module:
        raise SystemExit("Rebuild goldy-ffi with the exercise library before exporting.")
    runtime = (EDGE / "runtime.mjs").read_text(encoding="utf-8")
    if runtime.count("export class Goldy") != 1 or "</script" in runtime.lower():
        raise SystemExit("Review changes to the JavaScript interface before bundling.")
    html = (EDGE / "exercises.html.in").read_text(encoding="utf-8")
    html = html.replace("__GOLDY_RUNTIME__", runtime.replace("export class Goldy", "class Goldy"))
    html = html.replace("__GOLDY_WASM__", encode(module))
    for tag, token in (("style", "__STYLE_HASH__"), ("script", "__SCRIPT_HASH__")):
        blocks = re.findall(rf"<{tag}>(.*?)</{tag}>", html, re.DOTALL)
        if len(blocks) != 1 or html.count(token) != 1:
            raise SystemExit(f"Expected one inline {tag} block with a matching CSP hash.")
        html = html.replace(token, encode(hashlib.sha256(blocks[0].encode()).digest()))
    if re.search("__[A-Z_]+__", html):
        raise SystemExit("An exercise template placeholder is still unresolved.")
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=destination.parent, delete=False) as temp:
        tmp = Path(temp.name)
        temp.write(html.encode("utf-8"))
    try:
        os.replace(tmp, destination)
    finally:
        tmp.unlink(missing_ok=True)
    print(f"{hashlib.sha256(destination.read_bytes()).hexdigest()}  {destination}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path, nargs="?", default=ROOT / "build/Goldy-exercises.html")
    parser.add_argument("--wasm", type=Path,
                        default=Path(os.environ.get("CARGO_TARGET_DIR", ROOT / "target"))
                        / "wasm32-unknown-unknown/mobile/goldy_ffi.wasm")
    args = parser.parse_args()
    bundle(args.wasm, args.output)
