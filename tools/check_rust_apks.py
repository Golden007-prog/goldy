"""Fail if a new mobile package omits its Rust runtime, ABI or entry point."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os
import platform
import subprocess
import sys
import shutil
import zipfile

ROOT = Path(__file__).resolve().parents[1]
ABI = {"arm64-v8a":183, "armeabi-v7a":40, "x86":3, "x86_64":62}
SYMBOLS = [b"Java_in_goldenskaraoke_sankalp_GoldyRust_"+name for name in
           (b"dispatch", b"checkVoice", b"enrollVoice", b"resolveCursor", b"readFrame", b"patterns", b"resetStream", b"matches")]


def verify(path, app=False, sdk=None):
    name = "libgoldy_app.so" if app else "libgoldy_ffi.so"
    required = {"arm64-v8a","x86_64"} if app else ABI.keys()
    host = {"Linux":"linux-x86_64", "Darwin":"darwin-x86_64", "Windows":"windows-x86_64"}[platform.system()]
    readelf = Path(sdk or os.environ.get("ANDROID_HOME", ""),"ndk","27.2.12479018","toolchains","llvm","prebuilt",host,
                    "bin","llvm-readelf"+(".exe" if os.name=="nt" else ""))
    if not readelf.is_file():
        system_tool = shutil.which("readelf")
        if not system_tool:
            raise ValueError("Install NDK r27c or system readelf to inspect Rust libraries")
        readelf = Path(system_tool)
    with zipfile.ZipFile(path) as apk, TemporaryDirectory() as folder:
        if app and any(f"lib/{abi}/libonnxruntime.so" not in apk.namelist() for abi in required):
            raise ValueError("Missing on-device voice runtime")
        paths = [p for p in apk.namelist() if p.endswith("/"+name)]
        if sorted(paths)!=sorted(f"lib/{a}/{name}" for a in required):
            raise ValueError("Missing or duplicate Rust target")
        for item in paths:
            abi = item.split("/")[1]
            data = apk.read(item)
            if data[:4]!=b"\x7fELF" or int.from_bytes(data[18:20],"little")!=ABI[abi]:
                raise ValueError("Incorrect ELF target")
            lib = Path(folder,name)
            lib.write_bytes(data)
            table=subprocess.check_output([readelf,"--dyn-syms","--wide",lib])
            expected = (b"ANativeActivity_onCreate", b"android_main") if app else SYMBOLS
            for symbol in expected:
                if not any(row.rstrip().endswith(b" "+symbol) and b" UND " not in row for row in table.splitlines()):
                    raise ValueError(f"Missing Rust function {symbol!r}")
            load=subprocess.check_output([readelf,"-lW",lib],text=True)
            align=[int(row.split()[-1],0) for row in load.splitlines() if row.lstrip().startswith("LOAD ")]
            if not align or min(align)<16384:
                raise ValueError("Rust shared object lacks 16 KiB load alignment")
            print(path.name, abi, name, len(data), "bytes. Symbols and alignment OK.")


if __name__ == "__main__":
    if len(sys.argv)>1:
        verify(Path(sys.argv[1]))
    else:
        verify(ROOT/"androidApp/build/outputs/apk/debug/androidApp-debug.apk")
        verify(ROOT/"androidApp/build/outputs/apk/preview/androidApp-preview-unsigned.apk")
        verify(ROOT/"rustApp/build/outputs/apk/debug/rustApp-debug.apk",app=True)
