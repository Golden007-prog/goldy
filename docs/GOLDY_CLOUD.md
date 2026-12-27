# Building Goldy on Linux

Use a clean Linux x86-64 checkout. The host supplies a JDK 17, Python 3.10+, Node.js 22 or 24, curl, tar, unzip, Git, Docker on the local Unix socket and an Android SDK with the command-line tools. Set `ANDROID_HOME` and accept the SDK licenses on the build host. Use the ordinary build user with a writable cache. No phone, simulator, private signing material, application account, personal Gradle checkout or `local.properties` is needed.

```bash
bash tools/cloud-setup.sh
bash tools/cloud-verify.sh
```

Setup checks Java and Node, installs missing Android 35 and build tools 35.0.0 and 34.0.0 (the AGP 8.7.3 default), verifies Gradle 8.12 and Deno 2.9.10 archives before extraction, then warms the real test, lint and packaging tasks. Deno uses the checked-in frozen lock with JSR and npm dependencies, and no local node_modules. The database fixture uses a digest-pinned PostgreSQL 17 image. The original wrapper now also requests Gradle 8.12 with its distribution SHA-256. The scripts invoke the verified binary directly.

On a host with a read-only home, export `GOLDY_CACHE`, `GRADLE_USER_HOME`, `ANDROID_USER_HOME`, `KONAN_DATA_DIR` and `DENO_DIR` under a writable workspace before setup, and provide a writable Java user home. The managed host already supplies these except for `GOLDY_CACHE`. Use `GOLDY_CACHE=/workspace/goldy-tools bash tools/cloud-setup.sh` on this specific instance to reuse its verified archives. A prepositioned Gradle ZIP can also be supplied through `GOLDY_GRADLE_ZIP`. All checksums still apply. Set network access and trusted CAs during authorized environment setup. The repository never disables TLS verification or accepts licenses automatically.

Verification runs independent checks even if an earlier command fails, then exits nonzero on any failure. Inspect the printed `build/verify.*` directory for exit codes, command logs, JUnit reports and `results.json`. A new directory is used each time. Both Android debug test tasks and the test app JVM task are forced to execute. The seven Deno suites run cached-only without runtime permissions. SQL runs in a disposable offline container. See [database scope and portal checks](GOLDY_OFFLINE_CHECKS.md). Lint HTML and XML reports live under each module’s `build/reports`. Cloud sets `-PgoldyCloud` and builds `:androidApp:assembleDebugAndroidTest` against the debug app. On the authorized workstation, the existing signing configuration selects `release` and `:androidApp:assembleReleaseAndroidTest` remains available. Both are separate test APKs. Compiling them executes zero instrumentation tests. The production build never inherits test signing.

For a single suite:

```bash
source build/cloud-env.sh
gradle :shared:testDebugUnitTest --rerun :androidApp:testDebugUnitTest --rerun :cursorFixture:testDebugUnitTest --rerun --offline --no-daemon --max-workers=2
edge=(supabase/functions/{skydive-router,media-doc-worker,book-page-reader,voice-practice,goal-starter,goal-practice,goal-companion})
deno test --cached-only --frozen --node-modules-dir=none "${edge[@]}"
python3 -B tools/render_practice_replay.py
```

The last command builds an offline, interactive **simulated** walkthrough from the synthetic lesson’s JUnit output. It does not reproduce Android rendering. The [cursor checklist](GOLDY_ANDROID_CURSOR.md) and [independent test app](GOLDY_CURSOR_FIXTURE.md) separate host coverage from device-only questions.

## Replaying synthetic speech

After building debug, install or use a distribution FFmpeg with the `flite` filter. The optional [JVM replay](../tools/SpeakerReplay.java) uses only synthetic inputs and runs in an isolated process. The first run verifies and caches the matching desktop ONNX Runtime and Kotlin standard library from Maven Central. Neither library is added to a mobile build.

```bash
bash tools/replay-speakers.sh
GOLDY_REPLAY_SET=held-out bash tools/replay-speakers.sh
```

The script checks the speaker model SHA-256 from [NOTICE](../androidApp/src/main/assets/speaker/NOTICE.txt). Input is signed PCM16, mono, 16 kHz. Five CMU Flite settings use the system voices slt, rms, awb, kal and kal16. Kal and kal16 share a source voice and are always counted separately from other-speaker cases. These are correlated synthetic settings, never five independent volunteers. See [CMU Flite and license](http://www.festvox.org/flite/). No audio file, owner embedding or inference tensor is exported. The harness prints a SHA-256 over the ordered rendered WAV sources, timings and counts.

Reproduce an old/new comparison by assembling debug for each commit separately and using the same two harness files in each root. Keep the model, FFmpeg version, CPU settings and prompt set fixed. The development and held-out settings use different deterministic resampling ratios and different command phrases. They share underlying synthesizers. The enrollment passage, two independently rendered setup phrases and probe differ. Byte-identical takes fail setup. Background noise uses seed 81173 plus the voice index. Simulated streaming uses partial reads and ten offsets from 0 to 90 ms. The slower and faster tempo tests preserve pitch. The separate resampling tests change pitch as well. The stream check covers segmentation and local decisions. It never creates an Android recorder or sends a command. Timings are host JVM wall times on a monotonic clock. Do not infer device speed, older-speaker performance, or real owner acceptance from them.

## Continuous integration

`ship-mobile.yml` verifies pull requests without write access. The separate signing job requires a protected environment, explicit approved SHA and independent signature and release pins. See [release guide](GOLDY_RELEASE.md). Debug is nonpublishable, and the unsigned preview can only become a release through that gate. The separate manual `check-ios.yml` builds the real XcodeGen scheme and simulator target on macOS. No IPA is published.
