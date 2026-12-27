"""Verify Android packages and prepare the existing installer. No signing keys are read here."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import plistlib
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PORTAL = ROOT / "vercel-portal"
PUBLIC = PORTAL / "public"
SITE = "https://goldenskaraoke.in"
PACKAGE = "in.goldenskaraoke.sankalp"
MODEL = "assets/speaker/redimnet2_b2.onnx"
MODEL_HASH = "a499fc718847e33ac03fba276110362695fbdb2d98b9caf4d555e7da05fb75d0"
VERSION = r"(?:0|[1-9][0-9]*)(?:[.](?:0|[1-9][0-9]*)){2}"
SDK = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT", ""))
TOOLS = SDK / "build-tools/35.0.0"


def require(condition, error):
    if not condition:
        raise ValueError(error)


def sha256(path):
    with path.open("rb") as stream:
        digest = hashlib.sha256()
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
        return digest.hexdigest()


def fingerprint(value):
    result = value.strip().lower().replace(":", "")
    require(re.fullmatch("[a-f0-9]{64}", result), "Missing or invalid SHA-256 pin")
    return result


def app_links_pin(path):
    statement, = json.loads(path.read_text(encoding="utf-8"))
    target = statement["target"]
    require("delegate_permission/common.handle_all_urls" in statement["relation"]
            and target["namespace"] == "android_app" and target["package_name"] == PACKAGE,
            "Unexpected App Links target")
    pin, = target["sha256_cert_fingerprints"]
    return fingerprint(pin)


def production_pin():
    pin = fingerprint(os.environ.get("GOLDY_RELEASE_CERT_SHA256", ""))
    require(pin == app_links_pin(PUBLIC / ".well-known/assetlinks.json"),
            "Protected certificate pin and App Links disagree")
    return pin


def version():
    match = re.fullmatch(rf"MARKETING_VERSION = ({VERSION})\nCURRENT_PROJECT_VERSION = ([1-9][0-9]*)\n?",
                         (ROOT / "release.xcconfig").read_text(encoding="ascii"))
    require(match and int(match[2]) <= 2100000000, "Invalid release.xcconfig")
    return match[1], int(match[2])


def installer_version(html):
    links = re.findall(r'href="/downloads/([^"]+)"', html)
    require(len(links) == 3, "Check both installer buttons and the checksum link")
    match = re.fullmatch(rf"goldy-({VERSION})\.apk", links[0])
    require(match, "Invalid installer link")
    name = match[1]
    require(links == [f"goldy-{name}.apk"] * 2 + [f"goldy-{name}.sha256"]
            and re.findall(r'download="([^"]+)"', html) == [f"Goldy-{name}.apk"] * 2
            and re.findall(rf"Goldy ({VERSION}) · Android", html) == [name],
            "Installer contains inconsistent versions")
    return name


def render(html, name):
    previous = installer_version(html)
    result = html.replace(f"goldy-{previous}.", f"goldy-{name}.").replace(
        f"Goldy-{previous}.", f"Goldy-{name}.").replace(f"Goldy {previous} ·", f"Goldy {name} ·")
    require(installer_version(result) == name, "Incomplete installer update")
    return result


def check():
    name, code = version()
    app_links_pin(PUBLIC / ".well-known/assetlinks.json")
    header_map = {item["source"]: {h["key"]: h["value"] for h in item["headers"]}
                  for item in json.loads((PORTAL / "vercel.json").read_text())["headers"]}
    require(header_map["/downloads/:name.apk"]["Content-Type"] == "application/vnd.android.package-archive"
            and header_map["/downloads/:name.sha256"]["Content-Type"].startswith("text/plain"),
            "Missing download headers")
    html = (PUBLIC / "index.html").read_text(encoding="utf-8")
    render(html, name)
    previous = installer_version(html)
    record = (PUBLIC / f"downloads/goldy-{previous}.sha256").read_text().split()
    require(len(record) == 2 and fingerprint(record[0]) and record[1] == f"goldy-{previous}.apk",
            "Invalid installer checksum record")
    project = (ROOT / "iosApp/project.yml").read_text()
    for config in ("Debug", "Release"):
        require(f"{config}: ../release.xcconfig" in project, "XcodeGen must use release.xcconfig")
    for path in (ROOT / "iosApp").glob("*/Info.plist"):
        info = plistlib.loads(path.read_bytes())
        require(info["CFBundleShortVersionString"] == "$(MARKETING_VERSION)"
                and info["CFBundleVersion"] == "$(CURRENT_PROJECT_VERSION)", f"Stale {path}")
    print(f"Goldy {name} build {code}. Installer source {previous}.")
    return html


def binary(tools, name):
    return tools / (name + ".exe" if os.name == "nt" else name)


def inspect_manifest(path, tools, expected):
    badging = subprocess.check_output([binary(tools, "aapt"), "dump", "badging", path], encoding="utf-8")
    match = re.match(rf"package: name='([^']+)' versionCode='([0-9]+)' versionName='({VERSION})'", badging)
    require(match and match[1] == PACKAGE, "Wrong Android package")
    actual = match[3], int(match[2])
    require(expected is None or expected == actual, "Unexpected version name or version code")
    require("application-debuggable" not in badging, "Debuggable application")
    require("sdkVersion:'26'" in badging and "targetSdkVersion:'35'" in badging, "Unexpected Android SDKs")
    return actual


def inspect_payload(path, tools, expected):
    actual = inspect_manifest(path, tools, expected)
    subprocess.run([binary(tools, "zipalign"), "-c", "4", path], check=True)
    with zipfile.ZipFile(path) as archive:
        files = archive.namelist()
        require(len(files) == len(set(files)) and "classes.dex" in files, "Invalid APK contents")
        require(not any(f.lower().endswith((".wav", ".pcm", ".jks", ".keystore", ".p12", ".pem"))
                        or "speaker-fixtures" in f or Path(f).name.startswith(".env") for f in files),
                "Private files or test fixtures in APK")
        require(hashlib.sha256(archive.read(MODEL)).hexdigest() == MODEL_HASH, "Unexpected speaker model")
    return actual


def signatures(path, tools):
    return subprocess.run(["java", "-jar", tools / "lib/apksigner.jar", "verify", "--verbose",
                           "--print-certs", path], capture_output=True, encoding="utf-8")


def require_unsigned(path, tools):
    output = signatures(path, tools)
    # A tool failure or damaged signing block must never be mistaken for a clean build.
    require(output.returncode == 1 and output.stderr.strip().splitlines() ==
            ["DOES NOT VERIFY", "ERROR: Missing META-INF/MANIFEST.MF"], "Expected an unsigned preview")


def verify_signature(path, tools, pin):
    output = signatures(path, tools)
    require(output.returncode == 0, "Unsigned or modified APK")
    result = output.stdout
    require(not re.search(r"^Signer #\d+ certificate DN: .*(?:Android Debug|Goldy Fixture)", result, re.I | re.M),
            "Debug and disposable test certificates cannot be published")
    require(all(re.search(rf"^Verified using v{scheme} scheme .+: true$", result, re.M) for scheme in [2, 3]),
            "Both v2 and v3 signatures are required")
    signed = re.findall(r"^Signer #\d+ certificate SHA-256 digest: (\w+)$", result, re.M)
    require("Number of signers: 1\n" in result and signed == [pin], "Unexpected signing identity")


def verify(path, tools, pin, expected, digest=None):
    before = sha256(path)
    require(digest is None or before == fingerprint(digest), "APK checksum mismatch")
    verify_signature(path, tools, pin)
    actual = inspect_payload(path, tools, expected)
    require(sha256(path) == before, "APK changed during verification")
    print(f"Verified signed Android {actual[0]} build {actual[1]}, SHA-256 {before}")
    return actual, before


def live(directory, tools, pin, digest):
    digest = fingerprint(digest)
    # Only the fixed production origin. Do not follow a redirect to another channel.
    def fetch(relative, output):
        subprocess.run(["curl", "--disable", "--fail", "--silent", "--show-error",
                        "--max-time", "120", "--max-filesize", "120000000", "--output", output,
                        f"{SITE}/{relative}"], check=True)
        return output

    name = installer_version(fetch("", directory / "index.html").read_text(encoding="utf-8"))
    require(app_links_pin(fetch(".well-known/assetlinks.json", directory / "assetlinks.json")) == pin,
            "Live App Links differ from the trusted pin")
    filename = f"goldy-{name}.apk"
    record = fetch(f"downloads/goldy-{name}.sha256", directory / "checksum").read_text().split()
    require(record == [digest, filename], "Published checksum differs from the approved digest")
    apk = fetch("downloads/" + filename, directory / filename)
    actual, _ = verify(apk, tools, pin, None, digest)
    require(actual[0] == name, "Live installer and APK disagree")
    return apk, actual


def require_upgrade(previous, candidate):
    def parts(name):
        return tuple(map(int, name.split(".")))

    require(previous[1] < candidate[1] and parts(previous[0]) < parts(candidate[0]),
            "Refusing to reuse or roll back an Android build or installer URL")


def history(directory, tools, pin, exclude=()):
    """Restore only published, pinned historical APKs. Early releases predate the speaker model."""
    source = PUBLIC / "downloads"
    restored = []
    for record in sorted(source.glob("goldy-*.sha256")):
        name = record.with_suffix(".apk").name
        match = re.fullmatch(rf"goldy-({VERSION})[.]apk", name)
        require(match, "Invalid historical filename")
        if name in exclude:
            continue
        digest, apk = record.read_text(encoding="ascii").split()
        require(name == apk, "Checksum filename mismatch")
        target = directory / name
        subprocess.run(["curl", "--disable", "--fail", "--silent", "--show-error",
                        "--max-time", "120", "--max-filesize", "120000000",
                        "--output", target, f"{SITE}/downloads/{name}"], check=True)
        require(sha256(target) == fingerprint(digest), "Historical APK checksum mismatch")
        verify_signature(target, tools, pin)
        actual = inspect_manifest(target, tools, None)
        require(actual[0] == match[1], "Historical APK filename and version disagree")
        restored.append(target)
        print(f"Verified {name} build {actual[1]}")
    return restored


def stage(path, tools, pin, html, digest):
    candidate = version()
    name, _ = candidate
    updated = render(html, name)
    _, signed = verify(path, tools, pin, candidate, digest)
    with tempfile.TemporaryDirectory(dir=PUBLIC.parent) as temp:
        directory = Path(temp)
        previous, previous_version = live(directory, tools, pin, os.environ.get("GOLDY_LIVE_APK_SHA256", ""))
        require_upgrade(previous_version, candidate)
        target = directory / f"goldy-{name}.apk"
        shutil.copyfile(path, target)
        require(sha256(target) == signed, "APK changed during staging")
        target.with_suffix(".sha256").write_text(f"{signed}  {target.name}\n", encoding="ascii")
        (directory / "checksum").replace(previous.with_suffix(".sha256"))
        (directory / "index.html").write_text(updated, encoding="utf-8")
        archives = history(directory, tools, pin, exclude=(previous.name, target.name))
        published = {apk.name for apk in archives} | {previous.name, target.name}
        require(all(apk.name in published for apk in (PUBLIC / "downloads").glob("*.apk")),
                "Unknown APK in installer staging directory")
        for apk in archives:
            apk.replace(PUBLIC / "downloads" / apk.name)
        # Keep the previous verified download available. Switch links only after both files exist.
        for apk in (previous, target):
            for item in (apk, apk.with_suffix(".sha256")):
                item.replace(PUBLIC / "downloads" / item.name)
        (directory / "index.html").replace(PUBLIC / "index.html")
    check()
    print("Installer staged in vercel-portal. No deployment performed.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["check", "preview", "verify", "previous", "stage", "verify-live", "history"])
    parser.add_argument("apk", nargs="?", type=Path)
    parser.add_argument("--build-tools", type=Path, default=TOOLS)
    parser.add_argument("--sha256")
    args = parser.parse_args()
    tools, path = args.build_tools, args.apk
    html = check()
    if args.command == "check":
        return
    if args.command == "history":
        with tempfile.TemporaryDirectory() as temp:
            history(Path(temp), tools, production_pin())
        return
    if args.command in ("previous", "verify-live"):
        with tempfile.TemporaryDirectory() as temp:
            previous = args.command == "previous"
            digest = os.environ.get("GOLDY_LIVE_APK_SHA256") if previous else args.sha256
            require(digest, "Approved APK digest required")
            _, actual = live(Path(temp), tools, production_pin(), digest)
            if previous:
                require_upgrade(actual, version())
            else:
                require(actual == version(), "Unexpected live APK")
        return
    require(path and path.is_file(), "Specify an APK")
    if args.command == "preview":
        inspect_payload(path, tools, version())
        require_unsigned(path, tools)
        print("Preview only. Unsigned APK SHA-256 " + sha256(path))
    elif args.command == "verify":
        verify(path, tools, production_pin(), version(), args.sha256)
    else:
        stage(path, tools, production_pin(), html, args.sha256)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError, subprocess.CalledProcessError, zipfile.BadZipFile) as exc:
        sys.exit(f"Release check failed. {exc}")
