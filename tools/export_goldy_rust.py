"""Export the standalone Rust edition from HEAD with Python 3 and rustfmt."""
import argparse
import hashlib
import io
import os
from pathlib import Path
import subprocess
import zipfile

SOURCES = (
    "Cargo.toml", "Cargo.lock", "rust-toolchain.toml", "release.xcconfig",
    "rust/crates", "rust/public/supabase-key.txt", "rust/goldy.h", "rust/android.gradle.kts", "rustApp",
    "tools/build_goldy_rust.py", "tools/export_exercises.py", "tools/check_exercises.mjs",
    "rust/edge/runtime.mjs", "rust/edge/exercises.html.in", "vercel-portal/public", "androidApp/src/main/assets/speaker",
    "settings.gradle.kts", "build.gradle.kts", "gradle.properties", "rust/STANDALONE.md",
    "supabase/functions/goal-companion/documents.ts", "supabase/functions/goal-practice/routines.ts",
    "docs/RUST_SERVICES.md",
)


def catalogs(files, archive):
    # Compare the same document identifiers and routines without requiring a TypeScript runtime.
    tests = "rust/crates/server/src/services/tests.rs"
    for name, path, marker, expected in (
        ("documents", "supabase/functions/goal-companion/documents.ts", '{ id: "', 70),
        ("routines", "supabase/functions/goal-practice/routines.ts", '["', 420),
    ):
        fixture = f"fixtures/{name}.txt"
        rows = [s for s in archive.read(path).decode().splitlines() if marker in s]
        if name == "documents":
            rows = [marker + row.split(marker, 1)[1].split('"', 1)[0] + '"}' for row in rows]
        if len(rows) != expected or path.encode() not in files[tests]:
            raise ValueError(f"Review the {name} export against the current service.")
        files[fixture] = ("\n".join(rows) + "\n").encode()
        files[tests] = files[tests].replace(path.encode(), fixture.encode())
    files[tests] = subprocess.check_output(
        ["rustfmt", "--edition", "2024", "--emit", "stdout"], input=files[tests]
    )


def package(dest):
    commit = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
    raw = subprocess.check_output(["git", "archive", "--format=zip", commit, "--", *SOURCES],
                                  env={**os.environ, "TZ": "UTC"})
    with zipfile.ZipFile(io.BytesIO(raw)) as archive:
        timestamp = archive.infolist()[0].date_time
        files = {
            n: archive.read(n) for n in archive.namelist()
            if not n.endswith(("/", "compare_android.sh")) and not n.startswith("supabase/")
            and (not n.endswith(".java") or n == "rustApp/src/connected/java/in/goldenskaraoke/goldy/rust/GoldyActivity.java")
        }
        catalogs(files, archive)
    files["settings.gradle.kts"] = (files["settings.gradle.kts"].split(b"rootProject.name")[0] +
                                    b'rootProject.name = "GoldyRust"\ninclude(":rustApp")\n')
    plugin = next(s for s in files["build.gradle.kts"].splitlines() if b"com.android.application" in s)
    files["build.gradle.kts"] = b"plugins {\n" + plugin + b"\n}\n"
    files["gradle.properties"] = b"".join(
        line for line in files["gradle.properties"].splitlines(True) if not line.startswith(b"kotlin.")
    )
    files[".gitignore"] = (b"/target/\n/.gradle/\n**/build/\n**/scratch/\n*.apk\n*.wav\n"
                           b"*.keystore\n*.jks\n.env*\n/local.properties\n")
    files["README.md"] = files.pop("rust/STANDALONE.md") + (
        f"\n[Source commit {commit[:8]}](https://github.com/Golden007-prog/goldy/tree/{commit})\n"
    ).encode()
    for name in files:
        if (name.endswith((".kt", ".swift", ".ts", ".apk", ".wav", ".jks", ".keystore",
                           "keystore.properties", "local.properties")) or Path(name).name.startswith(".env")):
            raise ValueError(f"Unexpected export path {name}")
    with zipfile.ZipFile(dest, "x", compression=zipfile.ZIP_DEFLATED) as output:
        for name, content in sorted(files.items()):
            item = zipfile.ZipInfo(f"Goldy/{name}", date_time=timestamp)
            item.compress_type = zipfile.ZIP_DEFLATED
            item.external_attr = 0o100644 << 16
            output.writestr(item, content)
    print(f"{hashlib.sha256(dest.read_bytes()).hexdigest()}  {dest.name}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path, help="New ZIP file to create")
    args = parser.parse_args()
    dest = args.destination.absolute()
    os.chdir(Path(__file__).resolve().parents[1])
    package(dest)
