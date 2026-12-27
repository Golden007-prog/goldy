# Offline portal and database checks

Run these commands from a Linux checkout with Python 3, Node.js 22 or 24 and access to the local Docker socket. The first command downloads the official PostgreSQL image by its pinned digest. The second command uses only the local image.

```bash
python3 -B tools/check_offline_contracts.py --prepare-postgres
python3 -B tools/check_offline_contracts.py --postgres
```

For portal and static SQL checks alone, run `python3 -B tools/check_offline_contracts.py`. This narrower run does not verify PostgreSQL behavior. In CI, request the database run explicitly. If Docker, the image, or a SQL assertion is unavailable, that run fails.

## Scope

- The portal checks compare the installer buttons and integrity link, tracked checksum records, download names, OG routes, both association files and their JSON headers. Any APK already staged locally must match its record. The separate [release verifier](GOLDY_RELEASE.md) checks downloaded bytes, package and certificate.
- Synthetic inputs exercise the actual sign-in callback script and OG handler. Query strings and fragments must reach the fixed native callback by both the button and automatic redirect. The test substitutes all profile requests and checks the handle, encoded user ID, inert SVG text and outage fallback. No sign-in or browser session is used.
- The iOS custom scheme and association paths can be checked locally. The checked-in Apple association still uses the placeholder `TEAMID`. The team configuration test explicitly skips on this value. Real iOS Universal Links require the approved App ID prefix, an associated-domains entitlement for the host and a signed iOS build. Their behavior remains unverified.
- Migrations 001 and 002 are historical comments. They do not reconstruct the legacy schema, quota RPC, vault policies, storage, cron or auth triggers. The fixture supplies only relation names, local roles, synthetic user IDs and an `auth.uid()` function. Migration 003 runs against those placeholders, with revocations checked on the two restricted relations.
- PostgreSQL executes the actual migrations 004 through 008 twice. For the eleven owner tables the runner checks owner writes and reads, anonymous and foreign access, ownership changes, deletion and account cascade. For the five public catalogs it checks readable sample rows, denied writes and lack of truncate grants for both API roles. These tests exercise database enforcement under synthetic claims. They cannot verify the deployed schema, real token validation, production data, quota enforcement or service-role behavior.

The SQL runner launches a disposable PostgreSQL server under an unprivileged container user. It connects over a private Unix socket, disables network access, mounts no host directory, uses temporary database storage and rolls back the fixture transaction. It accepts no database URL. Do not apply the test SQL to any persistent database.
