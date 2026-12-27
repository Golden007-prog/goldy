"""Offline release guard regressions using minimal APKs and disposable local signers."""
import io
import json
import os
import plistlib
from contextlib import redirect_stdout
from pathlib import Path
import secrets
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import goldy_release as release
import test_report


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
    def archive(cls, package=release.PACKAGE, name=None, code=None, debug=False, test_only=False):
        manifest = cls.directory / "AndroidManifest.xml"
        manifest.write_text(f"""<manifest xmlns:android="http://schemas.android.com/apk/res/android"
            package="{package}" android:versionName="{name or cls.expected[0]}"
            android:versionCode="{code or cls.expected[1]}">
            <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
            <application android:debuggable="{str(debug).lower()}" android:testOnly="{str(test_only).lower()}"/>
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

    def test_reject_candidate_without_rust(self):
        with self.assertRaisesRegex(ValueError, "Missing or duplicate Rust target"):
            release.check_rust_apks.verify(self.source)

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

    def test_reject_test_only_manifest(self):
        with self.assertRaisesRegex(ValueError, "Test-only"):
            release.inspect_manifest(self.archive(test_only=True), release.TOOLS, self.expected)

    def test_reject_private_package_entries(self):
        release.inspect_filenames(["classes.dex", "assets/speaker/NOTICE.txt"])
        for filename in ["keystore.properties", "key.pfx", "signing.KEY", ".env.local", "profile.p12",
                         "private.jks", "voice.wav", "audio.pcm", "speaker-fixtures/raw", ".env/a"]:
            with self.subTest(filename=filename), self.assertRaisesRegex(ValueError, "Private"):
                release.inspect_filenames(["classes.dex", "assets/" + filename])

    def test_reject_test_classes_in_product_bytecode(self):
        release.inspect_dex(b"Lin/goldenskaraoke/sankalp/MainActivity;")
        for cls in [b"Lcom/goldy/cursorfixture/FixtureActivity;", b"Lin/goldenskaraoke/sankalp/SpeakerCheck;"]:
            with self.assertRaisesRegex(ValueError, "Test classes"):
                release.inspect_dex(cls)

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


class StagingTests(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.directory = Path(temporary.name)

    def test_require_http_200_mime_and_both_lengths(self):
        path = self.directory / "inert"
        path.write_bytes(b"five!")
        with patch.object(release.subprocess, "run") as curl:
            curl.return_value.stdout = "200\napplication/vnd.android.package-archive; charset=binary\n5"
            self.assertEqual(path, release.fetch("sample", path, release.APK_MIME, 5))
            with self.assertRaisesRegex(ValueError, "size"):
                release.fetch("sample", path, release.APK_MIME, 6)
            for status, mime, length, error in [
                ("302", release.APK_MIME, 5, "status"), ("200", "text/html", 5, "MIME"),
                ("200", release.APK_MIME, 4, "size"),
            ]:
                curl.return_value.stdout = f"{status}\n{mime}\n{length}"
                with self.subTest(error=error), self.assertRaisesRegex(ValueError, error):
                    release.fetch("sample", path, release.APK_MIME, 5)

    def test_refuse_a_previously_published_url_despite_channel_rollback(self):
        downloads = self.directory / "downloads"
        downloads.mkdir()
        (downloads / "goldy-1.1.0.sha256").touch()
        with patch.object(release, "PUBLIC", self.directory), patch.object(release, "fetch") as fetch:
            with self.assertRaisesRegex(ValueError, "already published"):
                release.history(self.directory, release.TOOLS, "", candidate=("1.1.0", 20))
            fetch.assert_not_called()

    def test_recheck_each_cached_archive_before_reuse(self):
        downloads = self.directory / "downloads"
        downloads.mkdir()
        (downloads / "goldy-1.1.0.sha256").write_text("0" * 64 + "  goldy-1.1.0.apk")
        (downloads / "goldy-1.1.0.apk").write_bytes(b"not the approved content")
        with patch.object(release, "PUBLIC", self.directory), patch.object(release, "fetch") as fetch:
            with self.assertRaisesRegex(ValueError, "checksum mismatch"):
                release.history(self.directory, release.TOOLS, "", candidate=("1.2.0", 20), cache=downloads)
            fetch.assert_not_called()

    def test_built_apple_products_keep_approved_version_and_extensions(self):
        name, code = release.version()
        for target in ["GoldenSankalp", *release.EXTENSIONS]:
            extension = target in release.EXTENSIONS
            metadata = plistlib.loads((release.ROOT / "iosApp" / target / "Info.plist").read_bytes())
            metadata.update(CFBundleExecutable=target,
                            CFBundleIdentifier=release.PACKAGE + ".ios" + ("." + target if extension else ""),
                            CFBundleShortVersionString=name, CFBundleVersion=str(code))
            folder = self.directory / "PlugIns" / f"{target}.appex" if extension else self.directory
            folder.mkdir(parents=True, exist_ok=True)
            (folder / "Info.plist").write_bytes(plistlib.dumps(metadata))
        with redirect_stdout(io.StringIO()):
            release.verify_ios(self.directory)
        metadata["CFBundleVersion"] = str(code - 1)
        (folder / "Info.plist").write_bytes(plistlib.dumps(metadata))
        with self.assertRaisesRegex(ValueError, "metadata"):
            release.verify_ios(self.directory)

    def test_snapshot_excludes_stale_results_and_reports_other_suites(self):
        marker = self.directory / "gradle.started"
        marker.touch()
        os.utime(marker, (100, 100))
        project = self.directory / "checkout"
        modules = ["shared", "androidApp", "cursorFixture"]
        sample = '<testsuite name="sample" tests="1"><testcase name="test" /></testsuite>'
        for module in modules:
            output = project / module / "build/test-results/testDebugUnitTest"
            output.mkdir(parents=True)
            xml = output / "TEST-example.xml"
            xml.write_text(sample)
            if module == "androidApp":
                os.utime(xml, (90, 90))
        test_report.capture(self.directory, modules, project)
        self.assertFalse((self.directory / "androidApp/TEST-example.xml").exists())
        (self.directory / "gradle.log").write_text(
            "> Task :shared:testDebugUnitTest\n> Task :androidApp:testDebugUnitTest FAILED\n"
            "> Task :cursorFixture:testDebugUnitTest\n")
        (self.directory / "edge.log").write_text("1 passed | 0 failed")
        (self.directory / "edge.xml").write_text(sample)
        with redirect_stdout(io.StringIO()):
            self.assertEqual(1, test_report.report(self.directory, modules))
            result = json.loads((self.directory / "results.json").read_text())
            self.assertEqual("unverified", result["androidApp"]["run"])
            self.assertIsNone(result["androidApp"]["totals"])
            for mod in ("shared", "cursorFixture", "edge"):
                self.assertEqual(1, result[mod]["totals"]["passed"])
            # A Gradle task failure remains a failure even when the emitted XML is all green.
            (self.directory / "androidApp/TEST-example.xml").write_text(sample)
            self.assertEqual(1, test_report.report(self.directory, modules))


if __name__ == "__main__":
    unittest.main(verbosity=2)
