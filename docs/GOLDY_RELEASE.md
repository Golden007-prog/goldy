# Android installer release

Goldy ships through the existing [installer](https://goldenskaraoke.in/#install). This repository prepares the signed installer in protected CI. Promotion remains a separate decision in the existing Vercel project. No push, pull request or tag publishes an APK or an iOS package.

## Candidate and checks

Change only [release.xcconfig](../release.xcconfig) for the marketing version and the increasing Android and iOS build number. Both must exceed the verified live release and every previously published build, including versions withdrawn in a rollback. Android reads the same values that XcodeGen supplies to the app and both extensions. Keep the checked-in installer on its current published download until signing and staging succeed.

From the repository root, run these checks with the Linux toolchain. They use no production credentials.

```bash
bash tools/cloud-setup.sh
bash tools/cloud-verify.sh

# To repeat the package checks independently
source build/cloud-env.sh
gradle :androidApp:assemblePreview --no-daemon --max-workers=2
python3 -B tools/goldy_release.py check
python3 -B tools/test_goldy_release.py
python3 -B tools/goldy_release.py preview androidApp/build/outputs/apk/preview/androidApp-preview-unsigned.apk
```

The preview uses release settings with signing explicitly disabled. Its unsigned bytes are the input to the protected signing job. Never distribute this file, a debug build, a test package or a previously cached release. A clean CI runner creates no local release key. Without valid workstation signing settings, `:androidApp:assembleRelease` fails. The preview verifier checks package identity, version, SDK levels, manifest, ZIP alignment, bundled model integrity and the absence of recording fixtures. Test-only manifests, nested APKs, fixture classes and private key files fail validation. Separate offline tests use tiny APKs and temporary signers. The publication verifier rejects those signers.

The Linux verification run saves fresh JUnit XML under the printed evidence directory, with separate folders for shared, Android and the debug fixture. A marker immediately before Gradle excludes stale results. A missing suite is unverified, and a failed Gradle test task fails the report even if it emitted passing test cases. Other completed suites remain visible in `results.json`.

The separate iOS workflow builds unsigned device and simulator products internally. It checks that XcodeGen preserves the existing app and extension property lists, then verifies the identifiers, executable names, version, consent descriptions, sign-in scheme and extension points in the built products. Host tests with synthetic property lists only exercise the checker.

The default public Google web audience remains active when `GCP_WEB_CLIENT_ID` is unset or blank. Override it only with a public web client ID. The OAuth secret stays with the provider.

## Protect the signing path

Use the repository's ordinary review and approval process. Repository administrators need to protect `main`, require PR review and passing checks, and protect changes to workflow, verifier, build and portal files. Configure the GitHub environment `goldy-android` with **Protected branches only**, required independent reviewers and prevention of self-review. Keep other branches out of the signing environment. The workflow requires the reviewed tip of `main` in the original repository and checks the environment rules before requesting approval. If these protections are unavailable, leave signing disabled.

Store the existing identity only in the protected release environment. Do not add these as general repository secrets or to a development computer.

| Environment setting | Purpose |
| --- | --- |
| Secret `GOLDY_KEYSTORE_BASE64` | Existing Android production keystore, base64 encoded |
| Secret `GOLDY_STORE_PASSWORD` | Password for that store |
| Secret `GOLDY_KEY_ALIAS` | Existing production key alias |
| Secret `GOLDY_KEY_PASSWORD` | Password for that alias |
| Variable `GOLDY_RELEASE_CERT_SHA256` | Public signing certificate SHA-256 from an independent trusted release record |
| Variable `GOLDY_LIVE_APK_SHA256` | SHA-256 of the last approved live APK from the release ledger |

No write token, service role, provider API key or Vercel credential is needed by this workflow. GitHub Actions uses read-only repository contents and its own run-scoped artifact service. If the keystore exceeds the environment's secret limit, keep signing with the approved external signing service and use the same verifier. Never substitute a new certificate or derive the trusted fingerprint from a candidate.

## Sign the reviewed bytes

1. After the checks and agreed acceptance tests pass, merge normally. Record the full approved `main` SHA. In **Actions → Verify Goldy and prepare the signed Android installer → Run workflow**, select `main` and supply that SHA.
2. Review the clean build, test results, candidate version, exact unsigned SHA-256 and commit in the run summary. Only then approve the environment. The separate signing runner accepts only the artifact ID produced in the same run. It recomputes the digest, checks the approved current APK against the public installer, App Links, checksum and version, checks every tracked historical download against its checksum, version and signing identity, and rechecks the tip of `main`. A missing historical APK or reused build number blocks signing.
3. The signing step writes the existing keystore only to a restricted temporary file and unlinks it on exit. No Gradle task receives the secrets. Staging requires one trusted signer with both APK v2 and v3 signatures. It rechecks the live release, verifies each cached historical APK again, restores the full download set and updates both installer buttons, version and checksum links together. A failed check leaves production untouched.
4. Download the immutable `verified-portal-<commit>-<attempt>` artifact within the repository retention period. Before promotion, preserve the complete bundle in the existing approved release archive under the source commit. Compare the archive and `goldy-release.json` SHA-256 values with the run summary and run `sha256sum -c goldy-portal.sha256`. The record ties the full commit to the package, version, build, signing certificate, byte count and signed digest. Verify the signed APK independently against the signed digest from the summary using the command below. Keep the run URL, approved commit, both APK digests, archive digest and current production deployment ID in the release record.

```bash
mkdir verified-portal
tar -xzf goldy-portal.tar.gz -C verified-portal
python3 -B tools/goldy_release.py verify "verified-portal/public/downloads/goldy-$VERSION.apk" --sha256 "$SIGNED_APK_SHA256"
```

Confirm that the recorded commit matches the approved SHA. Set `VERSION` to the reviewed marketing version, `SIGNED_APK_SHA256` and `SIGNED_APK_BYTES` to the approved digest and byte count in the run summary, and `GOLDY_RELEASE_CERT_SHA256` to the independent public certificate pin. Use the same reviewed source revision for verification.

### Existing Windows release service

On the already-approved signing workstation, keep the existing private signing configuration in place. Run the documented Gradle 8.12 signed build there. With both protected public pins set, run `tools/prepare-goldy-release.ps1` from the repository. Its existing `-Apk` and `-BuildTools` parameters are supported. Python 3, Java 17, curl and Android Build Tools 35.0.0 are required. The equivalent command for an already signed artifact is `python3 -B tools/goldy_release.py stage path/to/signed.apk`. Use a fresh checkout so no unrelated downloads are present. Staging updates only the local portal after verification.

## Promote and verify

The production domain belongs to the existing Vercel project `golden-karaoke`. Its last inspected deployment used the CLI. The hosted project root and promotion approvals were unavailable to this checkout. A release operator needs deployment and promotion rights scoped to that existing project. Do not create a new project or change the alias, integration or approval settings.

1. Confirm that the Vercel project ID, configured root and domain match the existing project. Recheck the current channel from a clean checkout of the reviewed commit with `python3 -B tools/goldy_release.py previous`. Stop on any drift.
2. From the approved release service, use the existing authenticated Vercel CLI to stage only the verified portal directory using `vercel deploy --prod --skip-domain --archive=tgz` with the existing project selected. Do not deploy the repository root. Preserve the project's approvals and access controls. Inspect the staged installer, both download buttons, APK and checksum, App Links, Universal Links, OAuth callback and OG route before promotion. Verify downloaded candidate bytes against the same signed SHA-256 and certificate. Confirm that the preceding production deployment ID is still active immediately before promotion.
3. Promote that exact deployment using the existing Vercel approval process. Run `python3 -B tools/goldy_release.py verify-live --sha256 "$SIGNED_APK_SHA256" --size "$SIGNED_APK_BYTES"` against the production channel. This checks HTTP 200, download MIME type, exact byte count, SHA-256, identity and both signature schemes. It also downloads and validates the historical APKs and checksum URLs from the promoted site. On failure, halt and use the project's approved rollback to the recorded preceding deployment. A site rollback does not downgrade already installed apps.
4. After verification update the live digest pin, release ledger, checked-in installer HTML and published checksum via normal review. Keep APKs out of Git. Reserve a higher version and build number for the next candidate.

No Supabase migration or function deployment is part of the signing procedure.
