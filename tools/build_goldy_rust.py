"""Compile the Rust mobile runtime. Cargo outputs are isolated from the APK staging directory."""
import argparse
import os
from pathlib import Path
import platform
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[1]
ANDROID = {
    "arm64-v8a": ("aarch64-linux-android", "aarch64-linux-android"),
    "armeabi-v7a": ("armv7-linux-androideabi", "armv7a-linux-androideabi"),
    "x86": ("i686-linux-android", "i686-linux-android"),
    "x86_64": ("x86_64-linux-android", "x86_64-linux-android"),
}
NDK = "27.2.12479018"


def command(*args, env=None):
    subprocess.run(args, cwd=ROOT, env=env, check=True)


def build(args):
    home = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not home:
        raise SystemExit("Set ANDROID_HOME to a licensed Android SDK.")
    host = {"Linux":"linux-x86_64", "Darwin":"darwin-x86_64", "Windows":"windows-x86_64"}[platform.system()]
    tools = Path(home, "ndk", NDK, "toolchains", "llvm", "prebuilt", host, "bin")
    if not tools.is_dir():
        raise SystemExit(f"Install ndk;{NDK} with sdkmanager.")
    dest = ROOT / ("rustApp" if args.app else "androidApp") / "build" / "rust-jni"
    name = "goldy-app" if args.app else "goldy-ffi"
    library = f"lib{name.replace('-', '_')}.so"
    for abi in args.abi or ANDROID:
        target, prefix = ANDROID[abi]
        win = os.name == "nt"
        cc = tools / (prefix + "26-clang" + (".cmd" if win else ""))
        linker = "CARGO_TARGET_" + target.upper().replace("-", "_") + "_LINKER"
        flags = linker.removesuffix("_LINKER") + "_RUSTFLAGS"
        cargo_dir = Path(os.environ.get("CARGO_TARGET_DIR", ROOT / "target")).resolve()
        env = dict(os.environ, CARGO_TARGET_DIR=str(cargo_dir))
        env.update({linker:str(cc), "CC_"+target:str(cc), "AR_"+target:str(tools / ("llvm-ar.exe" if win else "llvm-ar")),
                    flags:"-C link-arg=-Wl,-z,max-page-size=16384"})
        if args.offline:
            env["CARGO_NET_OFFLINE"]="true"
        command("cargo", "build", "--locked", "--profile", "mobile", "--lib", "-p", name, "--target", target, env=env)
        source = cargo_dir / target / "mobile" / library
        if source.read_bytes()[:4] != b'\x7fELF':
            raise SystemExit("Expected an Android shared library")
        staging = dest / abi
        staging.mkdir(parents=True, exist_ok=True)
        temp = staging / (library + '.tmp')
        shutil.copyfile(source, temp)
        temp.replace(staging / library)
        print("Built", abi, name, source.stat().st_size, "bytes", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--abi", choices=ANDROID, action="append")
    parser.add_argument("--app", action="store_true")
    parser.add_argument("--offline", action="store_true")
    build(parser.parse_args())
