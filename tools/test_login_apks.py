"""Offline policy tests. No production or test signing key is required."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET
import zipfile

import check_login_apks as check
import goldy_release as release

A = check.A
SAMPLE = """
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="in.goldenskaraoke.goldy.rust.connected" android:versionName="{version}-review"
    android:versionCode="{code}">
  <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
  <uses-permission android:name="android.permission.INTERNET"/>
  <uses-permission android:name="android.permission.RECORD_AUDIO"/>
  <application android:allowBackup="false" android:usesCleartextTraffic="false" android:label="Q &amp; A">
    <activity android:name="in.goldenskaraoke.goldy.rust.GoldyActivity" android:exported="true" android:launchMode="2">
      <meta-data android:name="android.app.lib_name" android:value="goldy_app"/>
      <intent-filter>
        <action android:name="android.intent.action.MAIN"/>
        <category android:name="android.intent.category.LAUNCHER"/>
      </intent-filter>
      <intent-filter>
        <action android:name="android.intent.action.VIEW"/>
        <category android:name="android.intent.category.DEFAULT"/>
        <category android:name="android.intent.category.BROWSABLE"/>
        <data android:scheme="goldensankalp" android:host="auth" android:path="/callback"/>
      </intent-filter>
    </activity>
  </application>
</manifest>"""


def example():
    version, code = release.version()
    return SAMPLE.format(version=version, code=code)


def signer(pin="a" * 64, common_name="Android Debug", count=1, v2="true", status=0):
    return subprocess.CompletedProcess([], status, stdout=f"""Verified using v2 scheme (APK Signature Scheme v2): {v2}
Number of signers: {count}
Signer #1 certificate DN: C=US, O=Android, CN={common_name}
Signer #1 certificate SHA-256 digest: {pin}
""")


class PackagePolicy(unittest.TestCase):
    def test_compiled_label_with_unescaped_ampersand(self):
        manifest = check.manifest_xml(example().replace("&amp;", "&"))
        self.assertEqual(manifest.find("application").get(A + "label"), "Q & A")
        check.check_manifest(manifest, "connected")

    def test_package_version_and_sdk_must_be_exact(self):
        for name, value in [("package", release.PACKAGE), (A + "versionCode", "1"),
                            (A + "versionName", release.version()[0])]:
            with self.subTest(name=name), self.assertRaises(ValueError):
                manifest = ET.fromstring(example())
                manifest.set(name, value)
                check.check_manifest(manifest, "connected")
        with self.assertRaises(ValueError):
            check.check_manifest(ET.fromstring(example().replace('targetSdkVersion="35"', 'targetSdkVersion="27"')), "connected")

    def test_backup_cleartext_and_hidden_instrumentation_forbidden(self):
        for key, value in [("allowBackup", "true"), ("usesCleartextTraffic", "true"),
                           ("networkSecurityConfig", "@xml/test"), ("testOnly", "true"),
                           ("debuggable", "true"), ("hasCode", "false")]:
            with self.subTest(key=key), self.assertRaises(ValueError):
                manifest = ET.fromstring(example())
                manifest.find("application").set(A + key, value)
                check.check_manifest(manifest, "connected")
        manifest = ET.fromstring(example())
        ET.SubElement(manifest, "instrumentation")
        with self.assertRaises(ValueError):
            check.check_manifest(manifest, "connected")

    def test_only_the_expected_launcher_and_callback_are_exported(self):
        for old, new in [('android:host="auth"', 'android:host="auth.invalid"'),
                         ('android:path="/callback"', 'android:pathPrefix="/callback"'),
                         ('android:path="/callback"', 'android:path="/callback/extra"'),
                         ('android:scheme="goldensankalp"', 'android:scheme="http"'),
                         ('android:path="/callback"', 'android:path="/callback" android:port="80"'),
                         ("GoldyActivity", "Other"), ("BROWSABLE", "OTHER"),
                         ('android:exported="true"', 'android:exported="false"'),
                         ('android:launchMode="2"', 'android:launchMode="0"'),
                         ("goldy_app", "other")]:
            with self.subTest(new=new), self.assertRaises(ValueError):
                check.check_manifest(ET.fromstring(example().replace(old, new)), "connected")
        manifest = ET.fromstring(example())
        manifest.find("application").append(ET.fromstring(example()).find("application/activity"))
        with self.assertRaises(ValueError):
            check.check_manifest(manifest, "connected")

    def test_integrated_review_accepts_only_the_production_https_host_and_paths(self):
        root = ET.fromstring(example())
        root.set("package", "in.goldenskaraoke.sankalp.review")
        for name in check.REVIEW_EXTRA:
            ET.SubElement(root, "uses-permission", {A + "name": name})
        activity = root.find("application/activity")
        activity.set(A + "name", "in.goldenskaraoke.sankalp.MainActivity")
        activity.remove(activity.find("meta-data"))
        custom = activity.find("intent-filter/data")
        custom.set(A + "pathPrefix", custom.attrib.pop(A + "path"))
        link = ET.SubElement(activity, "intent-filter", {A + "autoVerify": "true"})
        ET.SubElement(link, "action", {A + "name": "android.intent.action.VIEW"})
        for category in ("DEFAULT", "BROWSABLE"):
            ET.SubElement(link, "category", {A + "name": "android.intent.category." + category})
        for path in ("/u", "/auth/callback"):
            node = ET.SubElement(link, "data", {
                A + "scheme": "https", A + "host": "goldenskaraoke.in", A + "pathPrefix": path,
            })
        check.check_manifest(root, "review")
        root.find("application").set(A+"debuggable", "true")
        with self.assertRaisesRegex(ValueError, "debuggable"):
            check.check_manifest(root, "review")
        del root.find("application").attrib[A+"debuggable"]
        for key, value in [("host", "goldenskaraoke.in.invalid"), ("scheme", "http"), ("pathPrefix", "/")]:
            original = node.get(A + key)
            node.set(A + key, value)
            with self.subTest(key=key), self.assertRaises(ValueError):
                check.check_manifest(root, "review")
            node.set(A + key, original)
        link.set(A + "autoVerify", "false")
        with self.assertRaises(ValueError):
            check.check_manifest(root, "review")

    def test_offline_preview_forbids_network_and_browsable_intents(self):
        offline = ET.fromstring(example())
        offline.set("package", "in.goldenskaraoke.goldy.rust")
        offline.set(A + "versionName", release.version()[0])
        offline.find("application").set(A + "hasCode", "false")
        activity = offline.find("application/activity")
        activity.set(A + "name", "android.app.NativeActivity")
        permission = offline.find("uses-permission")
        offline.remove(permission)
        with self.assertRaises(ValueError):
            check.check_manifest(offline, "offline")
        activity.remove(activity.findall("intent-filter")[-1])
        check.check_manifest(offline, "offline")
        for kind in ["uses-permission", "uses-permission-sdk-23"]:
            permission.tag = kind
            offline.append(permission)
            with self.subTest(kind=kind), self.assertRaises(ValueError):
                check.check_manifest(offline, "offline")
            offline.remove(permission)

    def test_missing_or_unexpected_permissions_fail(self):
        for name in ("android.permission.RECORD_AUDIO", "android.permission.CAMERA"):
            manifest = ET.fromstring(example())
            manifest.find("uses-permission").set(A + "name", name)
            with self.subTest(name=name), self.assertRaises(ValueError):
                check.check_manifest(manifest, "connected")

    def test_production_key_or_invalid_signature_never_accepted(self):
        check.check_signer(signer())
        pin = release.app_links_pin(release.PUBLIC / ".well-known/assetlinks.json")
        for invalid in (signer(pin), signer(common_name="Somebody"), signer(common_name="Android Debug Staging"),
                        signer(count=2), signer(v2="false"), signer(status=1)):
            with self.assertRaises(ValueError):
                check.check_signer(invalid)

    def test_checksum_checked_before_external_tools(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp, "changed.apk")
            path.write_bytes(b"original")
            expected = release.sha256(path)
            path.write_bytes(b"changed")
            with self.assertRaisesRegex(ValueError, "checksum"), patch.object(release, "signatures") as called:
                check.verify(path, "connected", expected)
            called.assert_not_called()

    def test_artifact_change_while_inspecting_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp, "review.apk")
            path.write_bytes(b"original")
            with (patch.object(release, "signatures", return_value=signer()),
                  patch.object(subprocess, "check_output", return_value=example()),
                  patch.object(subprocess, "run"),
                  patch.object(check, "check_payload"),
                  patch.object(check.check_rust_apks, "verify", side_effect=lambda *_a, **_k: path.write_bytes(b"changed")),
                  self.assertRaisesRegex(ValueError, "changed during verification")):
                check.verify(path, "connected")

    def test_missing_abis_and_damaged_runtime_fail(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp, "bad.apk")
            with zipfile.ZipFile(path, "w") as apk:
                apk.writestr("classes.dex", b"test")
                apk.writestr("lib/arm64-v8a/libonnxruntime.so", b"changed")
            with self.assertRaisesRegex(ValueError, "ABI set"):
                check.check_payload(path, "connected")
            with zipfile.ZipFile(path, "a") as apk:
                apk.writestr("lib/x86_64/libonnxruntime.so", b"changed")
            with self.assertRaisesRegex(ValueError, "voice runtime"):
                check.check_payload(path, "connected")


if __name__ == "__main__":
    unittest.main(verbosity=2)
