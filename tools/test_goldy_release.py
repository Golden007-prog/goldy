"""Offline release guard regressions using minimal APKs and disposable local signers."""
import os
from pathlib import Path
import secrets
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import goldy_release as release


class PackageTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        temporary = tempfile.TemporaryDirectory()
        cls.addClassCleanup(temporary.cleanup)
        cls.directory = Path(temporary.name)
        cls.expected = release.version()
        cls.pin = release.app_links_pin(release.PUBLIC / ".well-known/assetlinks.json")
        cls.source = cls.archive()
        cls.test_apk = cls.sign("Goldy Fixture")
        cls.debug_apk = cls.sign("Android Debug")

    @classmethod
    def archive(cls, package=release.PACKAGE, name=None, code=None, debug=False):
        manifest = cls.directory / "AndroidManifest.xml"
        manifest.write_text(f"""<manifest xmlns:android="http://schemas.android.com/apk/res/android"
            package="{package}" android:versionName="{name or cls.expected[0]}"
            android:versionCode="{code or cls.expected[1]}">
            <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
            <application android:debuggable="{str(debug).lower()}"/>
        </manifest>""", encoding="utf-8")
        apk = cls.directory / f"{secrets.token_hex(8)}.apk"
        subprocess.run([release.binary(release.TOOLS, "aapt"), "package", "-M", manifest,
                        "-I", release.SDK / "platforms/android-35/android.jar", "-F", apk], check=True)
        return apk

    @classmethod
    def sign(cls, common_name):
        # No production credential paths or passwords. This directory is never an artifact.
        with tempfile.TemporaryDirectory(dir=cls.directory) as temp:
            key = Path(temp) / "fixture.p12"
            env = dict(os.environ, DISPOSABLE_PASSWORD=secrets.token_hex(20))
            subprocess.run(["keytool", "-genkeypair", "-keyalg", "RSA", "-alias", "fixture",
                            "-validity", "1", "-keystore", key, "-storetype", "PKCS12",
                            "-dname", "CN=" + common_name, "-storepass:env", "DISPOSABLE_PASSWORD"],
                           env=env, check=True, capture_output=True)
            apk = cls.directory / f"{common_name}.apk"
            subprocess.run(["java", "-jar", release.TOOLS / "lib/apksigner.jar", "sign",
                            "--ks", key, "--ks-pass", "env:DISPOSABLE_PASSWORD",
                            "--v2-signing-enabled", "true", "--v3-signing-enabled", "true",
                            "--v4-signing-enabled", "false", "--out", apk, cls.source],
                           env=env, check=True)
            return apk

    def test_allow_only_unsigned_preview_input(self):
        release.require_unsigned(self.source, release.TOOLS)
        with self.assertRaisesRegex(ValueError, "unsigned preview"):
            release.require_unsigned(self.test_apk, release.TOOLS)

    def test_reject_unsigned(self):
        with self.assertRaisesRegex(ValueError, "Unsigned"):
            release.verify(self.source, release.TOOLS, self.pin, self.expected)

    def test_reject_disposable_signer(self):
        with self.assertRaisesRegex(ValueError, "disposable"):
            release.verify(self.test_apk, release.TOOLS, self.pin, self.expected)

    def test_reject_debug_signer_on_non_debuggable_manifest(self):
        release.inspect_manifest(self.debug_apk, release.TOOLS, self.expected)
        with self.assertRaisesRegex(ValueError, "Debug"):
            release.verify(self.debug_apk, release.TOOLS, self.pin, self.expected)

    def test_reject_wrong_certificate_pin(self):
        with patch.dict(os.environ, GOLDY_RELEASE_CERT_SHA256="ff" * 32):
            with self.assertRaisesRegex(ValueError, "disagree"):
                release.production_pin()

    def test_reject_missing_certificate_pin(self):
        with patch.dict(os.environ, GOLDY_RELEASE_CERT_SHA256=""):
            with self.assertRaisesRegex(ValueError, "pin"):
                release.production_pin()

    def test_reject_wrong_package(self):
        with self.assertRaisesRegex(ValueError, "package"):
            release.inspect_manifest(self.archive(package="invalid.example"), release.TOOLS, self.expected)

    def test_reject_wrong_version(self):
        for apk in (self.archive(name="0.0.1"), self.archive(code=self.expected[1] + 1)):
            with self.subTest(apk=apk.name), self.assertRaisesRegex(ValueError, "version"):
                release.inspect_manifest(apk, release.TOOLS, self.expected)

    def test_reject_debuggable_manifest(self):
        with self.assertRaisesRegex(ValueError, "Debuggable"):
            release.inspect_manifest(self.archive(debug=True), release.TOOLS, self.expected)

    def test_reject_tampering(self):
        path = self.directory / "modified.apk"
        original = release.sha256(self.test_apk)
        data = bytearray(self.test_apk.read_bytes())
        data[100] ^= 1
        path.write_bytes(data)
        with self.assertRaisesRegex(ValueError, "checksum"):
            release.verify(path, release.TOOLS, self.pin, self.expected, original)
        with self.assertRaisesRegex(ValueError, "unsigned preview"):
            release.require_unsigned(path, release.TOOLS)
        with self.assertRaisesRegex(ValueError, "modified"):
            release.verify(path, release.TOOLS, self.pin, self.expected)

    def test_version_bump_updates_every_installer_link(self):
        html = (release.PUBLIC / "index.html").read_text(encoding="utf-8")
        updated = release.render(html, "19.2.1")
        self.assertEqual("19.2.1", release.installer_version(updated))
        self.assertEqual(updated, release.render(updated, "19.2.1"))
        with self.assertRaisesRegex(ValueError, "inconsistent"):
            release.installer_version(updated.replace("19.2.1", "19.0.0", 1))

    def test_reject_reuse_and_downgrade(self):
        release.require_upgrade(("1.9.9", 1), ("1.10.0", 2))
        for previous in [("1.1.1", 2), ("1.1.2", 1), ("1.2.0", 1)]:
            with self.subTest(previous=previous), self.assertRaisesRegex(ValueError, "roll back"):
                release.require_upgrade(previous, ("1.1.2", 2))


if __name__ == "__main__":
    unittest.main(verbosity=2)
