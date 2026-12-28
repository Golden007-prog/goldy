"""Verify Goldy's three Android review variants. No signing credentials are used.

Run without arguments to verify the assembled outputs. To check a copied artifact:
    python3 -B tools/check_login_apks.py --variant connected --sha256 HEX path.apk
"""
import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile

import check_rust_apks
import goldy_release as release
from goldy_release import require

ROOT = release.ROOT
A = "{http://schemas.android.com/apk/res/android}"
RUST = "in.goldenskaraoke.goldy.rust"
PACKAGES = {"review": release.PACKAGE + ".review", "connected": RUST + ".connected", "offline": RUST}
LAUNCHERS = {"review": release.PACKAGE + ".MainActivity", "connected": RUST + ".GoldyActivity",
             "offline": "android.app.NativeActivity"}
APK = {"review": ROOT / "androidApp/build/outputs/apk/review/androidApp-review.apk",
       "connected": ROOT / "rustApp/build/outputs/apk/connected/rustApp-connected.apk",
       "offline": ROOT / "rustApp/build/outputs/apk/debug/rustApp-debug.apk"}
# From the pinned onnxruntime-android 1.23.2 AAR in rustApp/build.gradle.kts
# after NDK r27c llvm-strip --strip-unneeded, the AGP packaging operation.
RUNTIME = {
    "arm64-v8a": "b67e18edab9f63f8672c2d4843266e226558099f1aaefe66bd033fdbe365987b",
    "armeabi-v7a": "d037b824ea613419aaa76cb245259a8acc1acca063fef28fb6f2e902b596368c",
    "x86": "bb01bdcf896ee1fec953c2c01a74e12945a68fe4fafd4b2061b06fc7b1ab9e44",
    "x86_64": "c85127fcb089c13937ac25fe2c66713379f9bece7667a4847c316ac2acceae28",
}
AUDIO = "android.permission.RECORD_AUDIO"
NETWORK = "android.permission.INTERNET"
REVIEW_EXTRA = {
    "android.permission." + p for p in (
        "ACCESS_NETWORK_STATE", "ACCESS_NOTIFICATION_POLICY", "RECEIVE_BOOT_COMPLETED",
        "SCHEDULE_EXACT_ALARM", "CAMERA", "SYSTEM_ALERT_WINDOW", "FOREGROUND_SERVICE",
        "FOREGROUND_SERVICE_MICROPHONE", "FOREGROUND_SERVICE_SPECIAL_USE", "POST_NOTIFICATIONS",
        "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "READ_PHONE_STATE", "ANSWER_PHONE_CALLS",
        "MODIFY_AUDIO_SETTINGS", "READ_CONTACTS",
    )
} | {"com.android.alarm.permission.SET_ALARM", PACKAGES["review"] + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"}
PERMISSIONS = {"offline": {AUDIO}, "connected": {AUDIO, NETWORK}, "review": {AUDIO, NETWORK} | REVIEW_EXTRA}
# The integrated host also handles public profile links. Its parser independently
# requires the entire callback path and rejects arbitrary suffixes.
CALLBACKS = {
    "review": {("goldensankalp", "auth", "pathPrefix", "/callback"),
               ("https", "goldenskaraoke.in", "pathPrefix", "/auth/callback"),
               ("https", "goldenskaraoke.in", "pathPrefix", "/u")},
    "connected": {("goldensankalp", "auth", "path", "/callback")},
    "offline": set(),
}


def manifest_xml(raw):
    # apkanalyzer prints bare ampersands in labels such as "WhatsApp & Call".
    require("<!DOCTYPE" not in raw, "Unexpected manifest declaration")
    return ET.fromstring(re.sub(r"&(?!amp;|lt;|gt;|apos;|quot;|#[0-9]+;|#x[0-9a-fA-F]+;)", "&amp;", raw))


def check_routes(app, variant):
    launcher = LAUNCHERS[variant]
    routes, launches = [], []
    for target in app:
        for rule in target.findall("intent-filter"):
            actions = [a.get(A+"name") for a in rule.findall("action")]
            categories = [c.get(A+"name") for c in rule.findall("category")]
            data = rule.findall("data")
            if "android.intent.category.LAUNCHER" in categories:
                require(actions == ["android.intent.action.MAIN"] and not data, "Invalid launcher filter")
                launches.append(target)
            if not data and "android.intent.category.BROWSABLE" not in categories and "android.intent.action.VIEW" not in actions:
                continue
            require(target.tag == "activity" and target.get(A+"name") == launcher and data and
                    actions == ["android.intent.action.VIEW"] and
                    sorted(categories) == ["android.intent.category.BROWSABLE", "android.intent.category.DEFAULT"],
                    "Unexpected callback receiver")
            require(len({node.get(A+"scheme") for node in data}) == 1, "Mixed callback schemes")
            for node in data:
                path_type = "path" if A+"path" in node.attrib else "pathPrefix"
                require(set(node.attrib) == {A+"scheme", A+"host", A+path_type}, "Unbounded callback")
                scheme = node.get(A+"scheme")
                if scheme == "https":
                    require(rule.get(A+"autoVerify") == "true", "App Links verification missing")
                routes.append((scheme, node.get(A+"host"), path_type, node.get(A+path_type)))
    require(len(launches) == 1 and launches[0].tag == "activity"
            and launches[0].get(A+"name") == launcher and launches[0].get(A+"exported") == "true"
            and launches[0].get(A+"enabled", "true") == "true", "Unexpected launcher")
    require(set(routes) == CALLBACKS[variant] and len(routes) == len(set(routes)), "Unexpected callback routes")
    if variant != "offline":
        require(launches[0].get(A+"launchMode") in ("singleTask", "2"), "Cannot resume the login activity")
    if variant != "review":
        links = [m.get(A+"value") for m in launches[0].findall("meta-data")
                 if m.get(A+"name") == "android.app.lib_name"]
        require(links == ["goldy_app"], "NativeActivity library mismatch")


def check_manifest(root, variant):
    version, code = release.version()
    expected_version = version if variant == "offline" else version + "-review"
    require(root.tag == "manifest" and root.get("package") == PACKAGES[variant], "Wrong review package")
    require(root.get(A+"versionCode") == str(code) and root.get(A+"versionName") == expected_version,
            "Unexpected review version")
    sdk, = root.findall("uses-sdk")
    require(sdk.get(A+"minSdkVersion") == "26" and sdk.get(A+"targetSdkVersion") == "35", "Wrong SDK")
    permissions = [node for node in root if node.tag.startswith("uses-permission")]
    require(len(permissions) == len(PERMISSIONS[variant])
            and all(p.tag == "uses-permission" and set(p.attrib) == {A+"name"} for p in permissions)
            and {p.get(A+"name") for p in permissions} == PERMISSIONS[variant], "Unexpected permissions")
    app, = root.findall("application")
    require(app.get(A+"allowBackup") == "false" and A+"backupAgent" not in app.attrib, "Backup enabled")
    # Target 35 defaults to no cleartext. Reject an explicit opt-in or an overriding policy.
    require(app.get(A+"usesCleartextTraffic", "false") == "false"
            and A+"networkSecurityConfig" not in app.attrib, "Cleartext or alternate network policy")
    require(app.get(A+"enabled", "true") == "true" and app.get(A+"testOnly", "false") == "false"
            and root.find("instrumentation") is None, "Not a standalone app")
    require(app.get(A+"hasCode", "true") == ("false" if variant == "offline" else "true"), "Wrong code loader")
    if variant in ("review", "connected"):
        require(app.get(A+"debuggable", "false") == "false", "Google login packages must not be debuggable")
    if variant == "connected":
        require(app.get(A+"usesCleartextTraffic") == "false", "Connected app must prohibit cleartext")
    check_routes(app, variant)


def check_signer(result):
    require(result.returncode == 0, "Unsigned or modified review APK")
    report = result.stdout
    require(re.search(r"^Verified using v2 scheme .+: true$", report, re.M), "APK v2 signature required")
    require(re.findall(r"^Number of signers: (\d+)$", report, re.M) == ["1"], "One signer required")
    names = re.findall(r"^Signer #\d+ certificate DN: (.*)$", report, re.M)
    require(len(names) == 1 and re.search(r"(?:^|,\s*)CN=Android Debug(?:,|$)", names[0]), "Not Android Debug")
    pins = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})$", report, re.M)
    production = release.app_links_pin(release.PUBLIC / ".well-known/assetlinks.json")
    require(len(pins) == 1 and release.fingerprint(pins[0]) != production, "Missing or production certificate")


def check_payload(path, variant):
    model = ROOT / "androidApp/src/main/assets/speaker/redimnet2_b2.onnx"
    key = (ROOT / "rust/public/supabase-key.txt").read_bytes().strip()
    require(key.startswith(b"sb_publishable_"), "Missing public app configuration")
    oauth = (b"https://rxtwlaxkkmbhjfrldchi.supabase.co", b"https://goldenskaraoke.in/auth/callback",
             b"goldensankalp://auth/callback", b"code_challenge_method=s256", b"grant_type=pkce", b"code_verifier", key)
    with zipfile.ZipFile(path) as apk:
        files = apk.namelist()
        release.inspect_filenames(files)
        require(apk.testzip() is None, "Damaged APK entries")
        abis = set(check_rust_apks.ABI) if variant == "review" else {"arm64-v8a", "x86_64"}
        require({p.split("/")[1] for p in files if p.startswith("lib/") and p.endswith(".so")} == abis,
                "Unexpected ABI set")
        for abi in abis:
            runtime = apk.read(f"lib/{abi}/libonnxruntime.so")
            require(hashlib.sha256(runtime).hexdigest() == RUNTIME[abi], f"Unexpected voice runtime in {abi}")
        needed = set(oauth) if variant == "review" else set()
        if variant != "offline":
            needed.add(("L" + LAUNCHERS[variant].replace(".", "/") + ";").encode())
        for item in files:
            if item.endswith(".dex"):
                dex = apk.read(item)
                release.inspect_dex(dex)
                needed = {value for value in needed if value not in dex}
        require(not needed, "Login adapter or PKCE configuration missing")
        if variant == "review":
            require(hashlib.sha256(apk.read(release.MODEL)).hexdigest() == release.MODEL_HASH,
                    "Unexpected speaker model")
        else:
            require(release.sha256(model) == release.MODEL_HASH, "Bad reference model")
            expected = model.read_bytes()
            for abi in abis:
                library = apk.read(f"lib/{abi}/libgoldy_app.so")
                require(expected in library, "Missing embedded speaker model")
                if variant == "connected":
                    require(all(marker in library for marker in (*oauth, PACKAGES[variant].encode())),
                            f"Missing login support in {abi}")


def verify(path, variant=None, digest=None, tools=release.TOOLS):
    path = Path(path).resolve(strict=True)
    before = release.sha256(path)
    require(digest is None or before == release.fingerprint(digest), "APK checksum mismatch")
    check_signer(release.signatures(path, tools))
    sdk = tools.parent.parent
    analyzer = sdk / "cmdline-tools/latest/bin" / ("apkanalyzer.bat" if os.name == "nt" else "apkanalyzer")
    raw = subprocess.check_output([analyzer, "manifest", "print", path], encoding="utf-8")
    root = manifest_xml(raw)
    if variant is None:
        variant = next((name for name, package in PACKAGES.items() if root.get("package") == package), None)
    require(variant in PACKAGES, "Unrecognized review variant")
    check_manifest(root, variant)
    subprocess.run([release.binary(tools, "zipalign"), "-c", "-P", "16", "4", path], check=True)
    check_payload(path, variant)
    check_rust_apks.verify(path, app=variant != "review", sdk=sdk)
    require(release.sha256(path) == before, "APK changed during verification")
    print(f"Nonpublishable {PACKAGES[variant]} {root.get(A+'versionName')} build {root.get(A+'versionCode')}, "
          f"{path.stat().st_size} bytes, SHA-256 {before}")
    return before


def check_public_config():
    # Both mobile clients must target the same public project. Never echo the value.
    config = ROOT / "shared/src/commonMain/kotlin/in/goldenskaraoke/sankalp/network/SarvamSupabaseRepository.kt"
    public = (ROOT / "rust/public/supabase-key.txt").read_text(encoding="utf-8").strip()
    require(re.fullmatch(r"sb_publishable_[A-Za-z0-9_-]+", public)
            and f'const val SUPABASE_PUBLISHABLE_KEY = "{public}"' in config.read_text(encoding="utf-8"),
            "Rust and integrated mobile public client settings disagree")


def main():
    check_public_config()
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path, nargs="?")
    parser.add_argument("--variant", choices=PACKAGES)
    parser.add_argument("--sha256")
    parser.add_argument("--build-tools", type=Path, default=release.TOOLS)
    args = parser.parse_args()
    if args.apk or args.variant:
        verify(args.apk or APK[args.variant], args.variant, args.sha256, args.build_tools)
    else:
        if args.sha256:
            parser.error("Choose a single APK or variant for --sha256")
        for variant, path in APK.items():
            verify(path, variant, tools=args.build_tools)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, subprocess.CalledProcessError, KeyError, zipfile.BadZipFile, ET.ParseError) as exc:
        print(f"Review verification failed: {exc}", file=sys.stderr)
        sys.exit(1)
