# Goldy 5.5.0 build 17 · Cloud checkpoint

Candidate on `codex/goldy-cursor-voice-coach`, based on `8825103ae5426f31f5dbdf32fde3f3907929008e`. No published changes. The release holds below apply even after local builds pass.

## Review guide

- [Cursor capabilities, examples, consent and limits](GOLDY_ANDROID_CURSOR.md). Start in **Voice → Cursor**. The [independent Search test app](GOLDY_CURSOR_FIXTURE.md) has a separate package, no release build and no requested permissions. The in-app practice sheet works locally using sample controls and a typed input. Both are distinct from the [private voice coach](GOLDY_COACH.md).
- [Capture ownership and upload checks](GOLDY_VOICE_BOUNDARIES.md). The speaker check applies its acceptance floor to each window, including the last. A verified wake cannot grant the separate command match. Voice changes span the listener, overlay, manual and private recorder leases, foreground practice, enrollment cancellation and in-app dispatch.
- [Linux setup, verification and host speaker replay](GOLDY_CLOUD.md). [Portal and migration scope](GOLDY_OFFLINE_CHECKS.md) and [release guide](GOLDY_RELEASE.md). No live functions or schema changed.
- [Historical A23 results](GOLDY_5_4_1_RELEASE.md) are unrelated to this run. The audit validator checked 1,056 historical records, six historical failed attempts and zero historical timeouts. No new reviews were appended to that ledger. Neither Ruflo nor Sarvam MCP was present. The repository Sarvam guidance, native adapters and offline contract tests were used. No provider credentials or real recordings were used.

## Baseline and intermediate evidence

Linux x86-64 Debian 13, Temurin 17.0.18+8, API 35 revision 2, Android build tools 34.0.0 and 35.0.0, Gradle 8.12, Python 3.12.14, Node 24.22.3 and Deno 2.9.10. The downloaded Gradle distribution matched the official SHA-256. Scope was host or CI only. No attached phone or preconfigured Android emulator was used.

| Run | Shared | Android | Fixture | Edge |
| --- | --- | --- | --- | --- |
| Baseline requested commands | 882 cached | 62 cached | Absent | 176 fresh |
| Baseline forced JVM rerun | 882 fresh | 62 fresh | Absent | Separate frozen-lock run passed 176 |
| First integration with all three test tasks completed | 923 passed, 1 failed | 79 passed | 5 passed | Separate |

Completed runs above had zero additional failures, errors, skips or test timeouts. The initial Deno run used the host's scoped import mapping. The new frozen lock resolves JSR directly. Several builds while source edits crossed module boundaries failed compilation. Those attempts have no passing suite credit. An earlier isolated cursor run rejected one incorrect safety decision. The language tests found a Bengali spelling case. Separate focused reruns passed after fixes. These checks overlap the integrated suites.

The base lint run found missing network-state permission twice and an implicit telephony requirement. Both were fixed. A subsequent run caught API checks, a deprecated tile launch and indentation. The integrated test failure involved a model of a weekly reading goal, ID 2100. A broad entry-term check confused “reading type” and a later clock time with a code. The correction preserves the original 4,200-plan assertion and checks the relation between an entry command and its digits.

The first Flite wake experiment reused a source through resampling. It was discarded. A second attempt correctly rejected identical synthesis across different spellings. The final harness rejects identical setup takes, separates two sample rates of the same Flite speaker, and uses distinct source utterances for enrollment, setup and test. A second overlap scan on an offset grid had no improvement on the development mixtures. It was discarded.

## Release holds

The public installer remained [5.4.1 build 16](https://goldenskaraoke.in/downloads/goldy-5.4.1.apk) with [SHA-256](https://goldenskaraoke.in/downloads/goldy-5.4.1.sha256) `eaf7fc486269ccccb22649703d561b62e4f27044d54699848af9fc502771870d`, 60,379,978 bytes. Both links on [the installer](https://goldenskaraoke.in/#install) matched. HTTPS checks returned 200 on the callback, checksum and association files. Android App Links matched the production certificate. The eight pinned historical APKs from build 9 through 16 were verified. The existing Vercel deployment `dpl_6mdrESRG2Xd18dhh6hheFfDHfWXR` is the rollback reference, pending a fresh check before any promotion. No alias moved.

At inspection, GitHub reported unprotected main and no environments. Signing requires a reviewed protected commit, independent approvals, the original signing identity and trusted public pins described in the release guide. Do not place them in this workspace. The Apple association has a placeholder team ID. The macOS workflow, Android hardware behavior, instrumented app interaction, live speech and device performance are unverified. No screenshots of an installed candidate were taken. The simulated lesson is a test-state replay. Real shared-room speech, older speakers, live notification delivery, phone calls, camera preview safety on-device and battery life remain unmeasured.

## Next action

Run the two Linux scripts and inspect the fresh reports from the exact review commit. Then use an approved isolated Android environment to exercise the two-Search fixture with an intervening keyboard or package change, an owner-checked follow-up and Stop. Verify zero late actions and capture evidence of target alignment. Keep external controls off by default. Protect main and configure required reviews and the signing environment before considering any release.

## Candidate validation

[Build 17 voice replay](GOLDY_5_5_VOICE.md) records the measured tradeoffs. On `e4c2ae4`, 941 shared and 79 Android JVM tests passed. A separate eight-test Robolectric run exercised the native fixture activity and revealed a clipped-row ordinal issue. The correction includes a regression test. See [the test guide](GOLDY_CURSOR_FIXTURE.md).

[The first PR run](https://github.com/Golden007-prog/goldy/actions/runs/52102451607) failed while packaging the instrumentation APK because the selected release subject requires its original keystore. Cloud now explicitly selects the debug subject. The release task still refuses missing credentials. Check the latest PR status and per-run evidence before any promotion. No instrumentation tests were executed.
