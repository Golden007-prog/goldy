"""Measure local C ABI requests with a monotonic host clock. No devices, accounts or providers."""
import ctypes
import json
import math
import os
from pathlib import Path
import platform
from time import perf_counter_ns

ROOT = Path(__file__).resolve().parents[1]
TARGET = Path(os.environ.get("CARGO_TARGET_DIR", ROOT / "target"))


def run():
    suffix = "dylib" if platform.system() == "Darwin" else "so"
    lib = ctypes.CDLL(str(TARGET / "mobile" / f"libgoldy_ffi.{suffix}"))
    dispatch = lib.goldy_dispatch
    dispatch.argtypes = [ctypes.c_char_p, ctypes.c_size_t, ctypes.c_void_p, ctypes.c_size_t]
    dispatch.restype = ctypes.c_size_t
    dst = ctypes.create_string_buffer(32768)

    def sample(data):
        start = perf_counter_ns()
        size = dispatch(data, len(data), dst, len(dst))
        micros = (perf_counter_ns() - start) / 1000
        if not 0 < size <= len(dst):
            raise ValueError("Invalid ABI response")
        result = json.loads(dst[:size])
        if result.get("ok") is not True:
            raise ValueError("Request rejected")
        return result["result"], micros

    def benchmark(label, make, expected):
        samples = []
        for index in range(1200):
            data = json.dumps(make(index), separators=(",", ":")).encode()
            result, micros = sample(data)
            if not expected(result):
                raise ValueError(f"Unexpected {label} result")
            if index == 0:
                print(f"{label} first {micros:.1f} us")
            if index >= 200:
                samples.append(micros)
        samples.sort()
        values = [samples[math.ceil(len(samples) * p / 100) - 1] for p in (50, 95, 100)]
        print(f"{label} n=1000 warmup=200 p50={values[0]:.1f} p95={values[1]:.1f} worst={values[2]:.1f} us")

    print("Local host timing for", sample(b'{"op":"version"}')[0])
    benchmark("browse", lambda i: {"op":"exercises","offset":(i*337)%62362},
              lambda r: r["total"]==62370 and len(r["items"])==8)
    queries = ["science", "money", "fractions", "coffee", "photosynthesis", "maths", "arts"]
    benchmark("search", lambda i: {"op":"exercises","query":queries[i%len(queries)]},
              lambda r: 0<=r["total"]<=62370 and len(r["items"])==min(8,r["total"]))
    commands = ["Hey Goldy, point to Search", "A little left", "Tap that", "Create draft"]
    benchmark("four commands", lambda i: {"op":"exercise","id":1+(i*331)%62370,"commands":commands},
              lambda r: r["effects"]==2 and r["card"]["left"] in r["output"] and r["card"]["right"] in r["output"])
    benchmark("local answer", lambda i: {"op":"local","text":f"{1+i} km in miles","now_ms":1800000000000,
              "offset_minutes":330,"locale":"en-IN"},lambda r:r["decision"]=="allow" and bool(r["answer"]))


if __name__ == "__main__":
    run()
