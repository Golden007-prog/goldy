"""Check the portal and migrations without application credentials or a live database."""
import argparse
import json
import os
from pathlib import Path
import plistlib
import re
import subprocess
import unittest
import xml.etree.ElementTree as ET

import goldy_release as release

ROOT = release.ROOT
PUBLIC = release.PUBLIC
TOOLS = Path(__file__).resolve().parent
SQL = sorted((ROOT / "supabase/migrations").glob("*.sql"))
IMAGE = "docker.io/library/postgres@sha256:84962f84a57fd2e6333de040999ad81cb6497e10bbf428579955fec06c5db325"
ANDROID = "{http://schemas.android.com/apk/res/android}"
OWNERS = {
    "user_onboarding_profiles", "user_books", "gym_flexible_state", "upcoming_life_events",
    "money_watchlist_offers", "skill_progress_items", "focus_daily_tasks", "family_circle_contacts",
    "scheduled_family_greetings", "social_buffer_posts", "user_voice_clones",
}
CATALOGS = {
    "workflow_registry", "skydive_idea_clusters", "touchless_scenario_clusters",
    "basic_voice_action_clusters", "omni_feature_clusters",
}


def docker(*args, **kwargs):
    # Never use a remote Docker context, an ambient database URL or a host-mounted checkout.
    env = os.environ.copy()
    for key in ("DOCKER_HOST", "DOCKER_CONTEXT", "DOCKER_TLS", "DOCKER_TLS_VERIFY", "DOCKER_CERT_PATH"):
        env.pop(key, None)
    subprocess.run(["docker", "--host=unix:///var/run/docker.sock", *args], env=env,
                   timeout=240, check=True, **kwargs)


def postgres():
    # Only 003 onward includes DDL. Exercise the IF NOT EXISTS / policy replacement path too.
    fixture = (TOOLS / "check_offline_contracts.sql").read_text(encoding="utf-8")
    body = "\n".join(path.read_text(encoding="utf-8") for path in SQL[2:] + SQL[3:])
    commands = fixture.replace("-- APPLY CHECKED-IN SQL HERE", body)
    docker("run", "--pull=never", "--rm", "--network", "none", "--read-only",
           "--cap-drop", "ALL", "--security-opt", "no-new-privileges=true",
           "--tmpfs", "/tmp:rw,mode=1777,size=300m", "--user", "postgres", "-i", "--entrypoint",
           "sh", IMAGE, "-ec", """
export PGDATA=/tmp/data PGHOST=/tmp
initdb --no-locale --encoding=UTF8 --auth-local=peer --auth-host=reject >/dev/null
pg_ctl -o "-c listen_addresses= -k /tmp" -l /tmp/server.log -w start
trap 'pg_ctl -m fast -w stop' EXIT
createdb goldy_migration_fixture
psql -X -v ON_ERROR_STOP=1 -qAt -d goldy_migration_fixture
""", input=commands, text=True)


class Portal(unittest.TestCase):
    def test_installer_and_tracked_digests(self):
        html = (PUBLIC / "index.html").read_text(encoding="utf-8")
        current = release.installer_version(html)
        self.assertIn('id="install"', html)
        self.assertIn('url=/#install', (PUBLIC / "get/index.html").read_text(encoding="utf-8"))
        records = sorted((PUBLIC / "downloads").glob("*.sha256"))
        self.assertIn(PUBLIC / f"downloads/goldy-{current}.sha256", records)
        for path in records:
            digest, name = path.read_text(encoding="ascii").split()
            self.assertRegex(digest, "^[0-9a-f]{64}$")
            self.assertEqual(path.with_suffix(".apk").name, name)
            apk = path.with_name(name)
            if apk.exists():
                self.assertEqual(release.sha256(apk), digest)

    def test_well_known_headers_and_og_rewrites(self):
        config = json.loads((release.PORTAL / "vercel.json").read_text())
        routes = {rule["source"]: rule["destination"] for rule in config["rewrites"]}
        for route in ("/u/:handle", "/api/og/:handle"):
            self.assertEqual(routes[route], "/api/og?handle=:handle")
        for file in ("assetlinks.json", "apple-app-site-association"):
            rule, = [rule for rule in config["headers"] if rule["source"] == "/.well-known/" + file]
            self.assertIn({"key": "Content-Type", "value": "application/json"}, rule["headers"])

    def test_android_app_links_and_callback(self):
        release.app_links_pin(PUBLIC / ".well-known/assetlinks.json")
        manifest = ET.parse(ROOT / "androidApp/src/main/AndroidManifest.xml")
        activity, = [a for a in manifest.findall("application/activity")
                     if a.get(ANDROID + "name") == ".MainActivity"]
        self.assertEqual(activity.get(ANDROID + "exported"), "true")
        routes = set()
        for rule in activity.findall("intent-filter"):
            if not any(a.get(ANDROID + "name") == "android.intent.action.VIEW" for a in rule.findall("action")):
                continue
            self.assertIn("android.intent.category.BROWSABLE", [c.get(ANDROID + "name") for c in rule.findall("category")])
            for data in rule.findall("data"):
                scheme, host, path = (data.get(ANDROID + key) for key in ("scheme", "host", "pathPrefix"))
                if scheme == "https":
                    self.assertEqual(rule.get(ANDROID + "autoVerify"), "true")
                routes.add((scheme, host, path))
        self.assertTrue({("https", "goldenskaraoke.in", "/auth/callback"), ("https", "goldenskaraoke.in", "/u"),
                         ("goldensankalp", "auth", "/callback")}.issubset(routes))

    def test_apple_paths_and_custom_scheme(self):
        links = json.loads((PUBLIC / ".well-known/apple-app-site-association").read_text())["applinks"]
        detail, = links["details"]
        self.assertEqual(detail["appID"].partition(".")[2], release.PACKAGE + ".ios")
        self.assertEqual(set(detail["paths"]), {"/auth/callback*", "/u/*"})
        info = plistlib.loads((ROOT / "iosApp/GoldenSankalp/Info.plist").read_bytes())
        self.assertTrue(any("goldensankalp" in group["CFBundleURLSchemes"] for group in info["CFBundleURLTypes"]))

    def test_apple_associated_domain_configuration(self):
        links = json.loads((PUBLIC / ".well-known/apple-app-site-association").read_text())["applinks"]
        team = links["details"][0]["appID"].partition(".")[0]
        if team == "TEAMID":
            self.skipTest("Placeholder TEAMID. iOS Universal Links have no verified team association.")
        self.assertRegex(team, r"^[A-Z0-9]{10}$")
        sources = [ROOT / "iosApp/project.yml", *(ROOT / "iosApp").rglob("*.entitlements")]
        self.assertTrue(any("applinks:goldenskaraoke.in" in file.read_text() for file in sources))

    def test_callback_and_synthetic_og_responses(self):
        callback = (PUBLIC / "auth/callback/index.html").read_text(encoding="utf-8")
        self.assertIn('name="referrer" content="no-referrer"', callback)
        self.assertIn('href="goldensankalp://auth/callback"', callback)
        self.assertNotRegex(callback, r"(?i)<script\b[^>]*\bsrc=")
        for command in [["--check", PUBLIC / "goldy.js"], [TOOLS / "check_offline_contracts.mjs"]]:
            subprocess.run(["node", *command], env={"PATH": os.environ["PATH"]}, timeout=15, check=True)


class Migrations(unittest.TestCase):
    def test_migration_inventory(self):
        self.assertEqual([file.name[:3] for file in SQL], [f"{n:03}" for n in range(1, 9)])
        for path in SQL[:2]:
            self.assertFalse(re.sub(r"--.*", "", path.read_text(encoding="utf-8")).strip(),
                             "Replace fixture stubs with restored migration DDL")

    def test_rls_declarations(self):
        sql = "\n".join(path.read_text(encoding="utf-8") for path in SQL[3:])
        sql = " ".join(re.sub(r"--.*", "", sql).lower().split())
        declared = re.findall(r"create table if not exists public\.(\w+)", sql)
        self.assertCountEqual(declared, OWNERS | CATALOGS)
        self.assertCountEqual(re.findall(r"alter table public\.(\w+) enable row level security", sql), declared)
        policies = re.findall(r'create policy "[^"]+" on public\.(\w+) ([^;]+);', sql)
        self.assertCountEqual([table for table, clause in policies], declared)
        for table, clause in policies:
            if table in OWNERS:
                self.assertEqual(clause, "for all using (auth.uid() = user_id) with check (auth.uid() = user_id)", table)
            else:
                self.assertRegex(clause, r"^for select (to anon, authenticated )?using \(true\)$", table)


class IsolatedPostgres(unittest.TestCase):
    def test_migration_replay_and_account_isolation(self):
        postgres()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--prepare-postgres", action="store_true", help="Fetch the digest-pinned PostgreSQL image during setup")
    parser.add_argument("--postgres", action="store_true", help="Require an isolated PostgreSQL run using the cached image")
    args = parser.parse_args()
    if args.prepare_postgres:
        docker("pull", IMAGE)
        if not args.postgres:
            raise SystemExit(0)
    suites = [Portal, Migrations]
    if args.postgres:
        suites.append(IsolatedPostgres)
    else:
        print("PostgreSQL not requested. Static migration checks only.")
    print("001–002 are comments only. Legacy schema, vault, auth and quota RPCs are unverified.")
    tests = unittest.TestSuite(unittest.defaultTestLoader.loadTestsFromTestCase(t) for t in suites)
    result = unittest.TextTestRunner(verbosity=2).run(tests)
    raise SystemExit(0 if result.wasSuccessful() else 1)
