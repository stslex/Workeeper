# CI Pipeline & Verification Tooling Refactor

## 1. Problem Statement & Baseline Measurements

Following the merge of PR #368 (`3272529e233b83981fb701539e744dc2e70e25cc`, tree `3bc18745c6c036e3f84d29cabbdd0abddaeed551` on `origin/dev`), pull-request CI takes ~3.5–4.5 hours wall-clock, allocates four `macos-26` runners per PR, rebuilds the Kotlin/Native graph repeatedly without build cache, executes source-mutating negative controls (`empty`, `process`, `ios_replacement_mutations.py`) and installed-app simulator UI suites on every PR commit, and maintains 45 top-level tracked scripts (9,487 lines) plus test fixtures under `.github/scripts/`.

### Measured Pre-Refactor Baseline

Measured on `origin/dev` (`3272529e2`) and PR run `49026439546` (wall-clock `21:07:59Z` → `00:46:15Z`, ~3h38m):

| Job / Step | Duration | Notes |
|---|---|---|
| `Build and Unit Tests` (`ubuntu-24.04`) | 44.7m | Monolithic sequential job |
| ↳ `assembleDebug` | 7.4m | |
| ↳ `assembleDebugAndroidTest` | 6.0m | |
| ↳ `:app:wear:assembleStoreRelease` | 3.3m | Forced `--rerun-tasks --no-build-cache` |
| ↳ `verifyPaparazziDebug` | 4.1m | |
| ↳ `detekt` | 1.7m | |
| ↳ `lintDebug` | 3.8m | |
| ↳ `testDebugUnitTest` | 10.3m | Partially cached (`FROM-CACHE`) on PRs |
| ↳ `:convention:check` | 2.3m | |
| `Release bundle identity` (`ubuntu-24.04`) | 13.4m | Uncached `--no-build-cache` |
| `KMP iOS installed app` (`macos-26`) | 165.4m | 4 app builds + 5 replacement/crash + mutation rebuilds |
| `KMP iOS simulator` (`macos-26`) | 83.0m | 74.9m forced uncached Native tests (`--no-parallel`) |
| `KMP iOS device links` (`macos-26`) | 10.6m | 21 `linkDebugTestIosArm64` binaries |
| `KMP iOS kit smoke` (`macos-26`) | 0.6m | Cross-VM ZIP download & provenance replay |
| `Resolve Native source` (`ubuntu-24.04`) | 0.1m | Cross-job SHA/tree resolution |

Baseline repository verification inventory at `origin/dev`:
- `.github/scripts/`: 45 top-level tracked files, 9,487 lines (`fixtures/assert_play_bundle/*` has 9 files; `fixtures/kmp_native_attempt_3_toolchains.json` has 1 file).
- KMP Native roster (`gradle/kmp-native-identities.json`): 21 modules, 141 classes, 1,039 test cases (`iosSimulatorArm64Test.<fqcn>` / `<name>[iosSimulatorArm64]`). Six additional KMP modules have no `commonTest` or `ios*Test` source sets (`core:core`, `core:data:backup:api`, `core:data:dataStore`, `core:data:exercise`, `core:ui:design-tokens`, `feature:app-dialogs:api`).
- MVI host identities: 20 cases in `:core:ui:mvi:testAndroidHostTest`.
- MVI device identities: 2 cases in `:core:ui:mvi:connectedAndroidDeviceTest`.
- Installed `iosApp` positive identities: 9 `REQUIRED` XCTest/XCUITest cases (including `recovery` sentinel verification) plus 5 Phase 9 replacement crash checkpoints (`Warm`, `Prepared`, `Renamed`, `Committed`, `Delivered`).
- GitHub Actions cache footprint: ~8.5 GB of 10 GB repository quota (`gradle-home-v1` ~1.64 GB, `konan-macOS` ~580 MB, `konan-Linux` ~196 MB).

---

## 2. Target CI Architecture

Target warm-cache PR and `dev` wall-clock budget is ≤ 15 minutes across parallel `ubuntu-24.04` jobs and a single `macos-26` runner, with zero path filters on `pull_request` or `push` to `master`/`dev`.

```mermaid
flowchart TB
    Trigger["pull_request / push (master, dev) / workflow_dispatch / workflow_call"]
    Trigger --> L1["android-unit-tests (ubuntu-24.04, RO cache)"]
    Trigger --> L2["android-assembly-goldens (ubuntu-24.04, RW on push)"]
    Trigger --> L3["android-static-analysis (ubuntu-24.04, RO cache)"]
    Trigger --> RB["release-bundles: Release bundle identity (ubuntu-24.04, RO cache)"]
    Trigger --> MAC["kmp-ios-kit-smoke: KMP iOS kit smoke (macos-26, RW on push)"]
    L1 --> GATE["build: Build and Unit Tests (ubuntu-24.04 fail-closed gate)"]
    L2 --> GATE
    L3 --> GATE
    Trigger --> MG["mockup_gate.yml: Mockup Appearance Gate"]

    REL["android_deploy_prod.yml (workflow_dispatch on release branch)"]
    REL --> GUARD["guard"]
    GUARD --> RBUILD["android_build_unified.yml"]
    RBUILD --> UIT["ui_tests.yml (smoke emulator suite)"]
    RBUILD --> IOSUIT["ios_ui_tests.yml (installed app, 5 crash points, 21 device links, sync proof)"]
    UIT --> DEPLOY["deploy (Play, tag, merge)"]
    IOSUIT --> DEPLOY
```

### 2.1 `android_build_unified.yml` Topology & Required Check Preservation

- **Triggers (no path filters):** `push` (`branches: [ master, dev ]`, `paths-ignore` removed), unconditional `pull_request`, `workflow_dispatch`, and `workflow_call` (`inputs.ref`).
- **Required Ruleset Check Names Preserved (`8116593`):**
  - `Build and Unit Tests` (`build` job): `ubuntu-24.04`, `if: always()`, `needs: [android-unit-tests, android-assembly-goldens, android-static-analysis]`, `timeout-minutes: 10`. Fails closed unless all three producer results are `success`.
  - `KMP iOS kit smoke` (`kmp-ios-kit-smoke` job): single `macos-26` job (`timeout-minutes: 120` cold-cache ceiling; ~10–15m warm-cache target).
  - `Release bundle identity` (`release-bundles` job) and `Mockup Appearance Gate` (`mockup_gate.yml`) remain independent checks.

### 2.2 Parallel Linux Producers (`ubuntu-24.04`)

All three Linux producers copy `.github/properties/gradle-ci.properties` and `.github/properties/gradle-convention-ci.properties`, run with `-PciVerification=true --build-cache`, and share `GRADLE_BUILD_ACTION_CACHE_KEY_JOB: build`:

1. **`android-unit-tests` (40m timeout):**
   - Runs `testDebugUnitTest verifyHostUnitTestFloor :core:ui:mvi:verifyMviHostIdentities` (adding `-PwearUnitTestFlavors=store` on `pull_request`) under `run_with_resource_samples.sh`.
   - Runs `:app:wear:assembleStoreRelease :app:wear:testStoreReleaseUnitTest -Pandroid.onlyEnableUnitTestForTheTestedBuildType=false --tests '*ReleaseRuntimeBoundaryTest*' :app:wear:verifyWearReleaseBoundaryIdentities -PciVerification=true --build-cache` (reusing `~/.m2/repository/org/robolectric/` populated on the same runner).
   - Publishes `Unit Test Results` and `Detailed Unit Test Report`, and uploads failure XMLs on failure.
2. **`android-assembly-goldens` (40m timeout):**
   - Runs `assembleDebug`, stops Gradle/Kotlin daemons, runs `assembleDebugAndroidTest --max-workers=2`, and runs `verifyPaparazziDebug` (retaining `paparazzi-failure-diffs` on failure).
   - Designated sole Linux cache writer on `push` to `master`/`dev` for both Gradle User Home (`setup-gradle@v5`) and `~/.konan`.
3. **`android-static-analysis` (40m timeout):**
   - Runs `./gradlew -p build-logic :convention:check -PciVerification=true --no-build-cache --no-configuration-cache --console=plain`.
   - Runs `:verifyKmpMigrationContracts verifyKmpNativeTargets :verifyKmpNativeRoster -PciVerification=true --build-cache --no-configuration-cache`.
   - Runs `lintDebug --max-workers=2 --no-configuration-cache`, standalone `detekt --no-configuration-cache`, and `:lint-rules:test`.
   - Runs `assert_wear_transport_gate.py --self-test` + scan, `personal_data_gate.py -v`, and `python3 -m unittest discover -s .github/scripts -p 'test_*.py' -v`.
   - Uploads Detekt/Lint reports and PR lint annotations.
4. **`release-bundles` (60m timeout):**
   - Keeps `bundletoolClasspath`, `:app:store:bundleRelease`, `:app:wear:bundleStoreRelease` (`-x :app:store:uploadCrashlyticsMappingFileRelease`), dry-run verification, Play bundle identity assertions, swap control, screenshot gate, and release helper self-tests, now consuming the shared `build` Gradle cache in read-only mode.

### 2.3 Single macOS Runner (`kmp-ios-kit-smoke`, `macos-26`)

Consolidates `resolve-native-source`, `kmp-ios-simulator`, `kmp-ios-app`, and `kmp-ios-device` into one `macos-26` job (`timeout-minutes: 120` cold-cache ceiling; ~10–15m warm-cache target):

1. Selects `/Applications/Xcode_26.6.app/Contents/Developer`, verifies Xcode 26.6 and an iOS runtime, sets up JDK 21, `setup-gradle@v5` (read-only on PRs, read-write on `push` to `master`/`dev`), copies `.github/properties/gradle-macos-ci.properties`, restores `~/.konan` (`konan-macOS-kotlin-<kotlin>-xcode-<build>-<targets>`), and configures ephemeral signing material.
2. Provisions 1 owned `iPhone 17 Pro` simulator, boots it, and runs `./gradlew verifyKmpIosSimulatorTests compileKmpIosDeviceTargets -PciVerification=true --build-cache --continue --full-stacktrace --console=plain`:
   - Executes all 21 `iosSimulatorArm64Test` tasks (serialized via `IosSimulatorSerial` build service instead of `--no-parallel`), checks `:verifyKmpNativeRoster`, `:exportKmpVerificationModel`, all 21 `verifyIosSimulatorTestIdentities` tasks (1,039 identities), and `:app:ios:proveIosInstallEpochRelaunch` (2-process epoch proof).
   - Compiles `compileKotlinIosArm64` across all 21 KMP Native modules so device compilation regressions fail on every PR.
3. Tears down the simulator (`if: always()`) and uploads Native XMLs and relaunch receipts.
4. Runs compile-only `xcodebuild build-for-testing` (`WORKKEEPER_CI_GRADLE=YES`, generic iOS Simulator destination with `EXCLUDED_ARCHS=x86_64`, zero booted simulators), asserting `Workeeper.app`, `WorkeeperTests.xctest`, `WorkeeperUITests-Runner.app`, and `.xctestrun` are built and zero simulators are `Booted`.
5. On `push` to `master`/`dev` only: links `:core:ui:navigation:linkDebugTestIosArm64` so `~/.konan` warms both `ios_arm64-*` and `ios_simulator_arm64-*` dependency compiler caches, asserts both cache directories exist, stops Gradle/Kotlin daemons, removes `*.lock` / `*.tmp`, rejects any `.kexe` inside `~/.konan`, and saves `~/.konan` on cache miss.

---

## 3. Cache Write/Read Matrix & Anti-Vacuity Contract

### 3.1 Cache Write/Read Matrix

| Job | Runner | Gradle Cache (`setup-gradle@v5`, key `build` on Linux) | `~/.konan` Cache |
|---|---|---|---|
| `android-unit-tests` | `ubuntu-24.04` | Read-only always | Restore only |
| `android-assembly-goldens` | `ubuntu-24.04` | Read-write on `push` (`master`/`dev`); RO on PR | Save on `push` miss (`master`/`dev`) |
| `android-static-analysis` | `ubuntu-24.04` | Read-only always | Restore only |
| `release-bundles` | `ubuntu-24.04` | Read-only always | Not used |
| `kmp-ios-kit-smoke` | `macos-26` | Read-write on `push` (`master`/`dev`); RO on PR | Save on `push` miss (`master`/`dev`) |
| `ui_tests.yml` | `ubuntu-24.04` | `actions/cache@v4` (existing) | Not used |
| `ios_ui_tests.yml` | `macos-26` | Read-only always | Restore only |

`kmp_native_cache_key.py` computes `konan-macOS-kotlin-<kotlin>-xcode-<xcode_build>-<sorted_targets>` on macOS (reading `xcodebuild -version` `Build version`) with fallback restore prefixes `konan-macOS-kotlin-<kotlin>-xcode-<xcode_build>-` and `konan-macOS-kotlin-<kotlin>-`. Linux keeps `konan-Linux-kotlin-<kotlin>-<sorted_targets>`.

### 3.2 Anti-Vacuity Contract (`-PciVerification=true`)

Applied by `CiVerificationConventionPlugin` (`workeeper.ci.verification` on root `build.gradle.kts`) and `build-logic/convention/build.gradle.kts`:

1. **Test & Verification Tasks Never Reused:** When `-PciVerification=true` is active:
   - Every `AbstractTestTask` (`Test`, `KotlinNativeTest`, `KotlinNativeSimulatorTest`), every `CiVerificationTask` (`Verify*`, `Export*`, `Prove*`), every `Detekt` task, and every `linkDebugTestIosArm64` task sets `outputs.upToDateWhen { false }` and `outputs.doNotCacheIf("CI test execution is never cached") { true }`.
   - Before each `AbstractTestTask` runs, any stale `*.xml` files in `reports.junitXml.outputLocation` are deleted.
   - An invocation-scoped `CiInvocationClock` build service records `startedAtMillis` at first task execution.
2. **Typed XML Identity & Freshness Enforcement (`VerifyJUnitIdentitiesTask`):**
   - Rejects malformed/unparseable XML, nested `<testsuite>`, negative or non-integer counts, suite `tests != <testcase>` count, `failures != 0`, `errors != 0`, unexpected `<skipped>`, duplicate `(classname, name)` tuples, missing expected roster identities, `< 1` executed testcase, stale XML (`mtime < freshAfterMillis`), and total suite/testcase counts below `host-unit-test-floor.json`.
   - Uses `StrictJson` (rejecting duplicate JSON keys) when loading rosters.
   - Ordered with `dependsOn` inside single invocations or `mustRunAfter` with explicit freshness markers (`build/kmp-verification/mvi-device-test-start`) for multi-step emulator runs so real test failures are never masked while missing/vacuous XML always fails closed.

---

## 4. Release-Only UI Testing Architecture

- **Android (`ui_tests.yml`):** Remains excluded from PRs and `dev` pushes; invoked by `android_deploy_prod.yml` (`test_suite: smoke`) and manual/scheduled runs. `.github/scripts/run_smoke_ui_tests.sh` replaces `assert_mvi_device_identities.py` with `./gradlew :core:ui:mvi:verifyMviDeviceIdentities -PciVerification=true -Dorg.gradle.jvmargs=-Xmx3g --console=plain`.
- **iOS (`ios_ui_tests.yml`):** New workflow triggered ONLY by `workflow_dispatch` and `workflow_call` (never `pull_request` or `push`). Runs on `macos-26` (read-only caches):
  1. Executes `./gradlew :exportKmpVerificationModel verifyKmpIosDeviceLinks :app:ios:linkDebugTestIosSimulatorArm64 -PciVerification=true --build-cache --continue --console=plain` (verifying 21 fresh non-empty `IOS` binaries via `/usr/bin/vtool -show-build`).
  2. Provisions one owned `iPhone 17 Pro` simulator and runs `prove_ios_install_epoch_sync.py`.
  3. Runs slimmed `run_ios_app.py`: builds `Workeeper` scheme once (`build-for-testing` with `WORKKEEPER_CI_GRADLE=YES`), stops Gradle/Kotlin daemons, installs static photo fixture `iosApp/WorkeeperUITests/Fixtures/workeeper-picker.png`, runs ordinary `WorkeeperTests`/`WorkeeperUITests` (9 `REQUIRED` identities + `recovery` sentinel), builds Debug replacement fixture once (`WORKKEEPER_REPLACEMENT_FIXTURE=YES`), stops daemons, and executes the 5 crash/replacement checkpoints (`Warm`, `Prepared`, `Renamed`, `Committed`, `Delivered`) with direct validation.
- **Release Wiring (`android_deploy_prod.yml`):** Adds `ios_ui_tests` job (`needs: [ guard, build ]`, `if: ${{ !inputs.skip_ui_tests }}`, `uses: ./.github/workflows/ios_ui_tests.yml`) and gates `deploy` on both `ui_tests` and `ios_ui_tests`.

---

## 5. Complete 45-File `.github/scripts/` Disposition Table

Baseline: 45 top-level tracked files (9,487 LOC) + 10 fixture files under `.github/scripts/fixtures/`.

| # | File | Baseline LOC | Disposition | Semantic Owner / Replacement |
|---|---|---|---|---|
| 1 | `android_daemon_cleanup.py` | 118 | `DELETE` | Split Linux topology eliminates mid-job daemon-telemetry wrapper |
| 2 | `android_gradle_checkpoint.py` | 410 | `DELETE` | 3-way Linux split replaces 30s GitHub Check telemetry loop |
| 3 | `assert_kmp_ios_smoke.py` | 101 | `DELETE` | `VerifyJUnitIdentitiesTask` (`verifyIosSimulatorTestIdentities`) + `ProveIosInstallEpochRelaunchTask` |
| 4 | `assert_mvi_device_identities.py` | 36 | `DELETE` | `:core:ui:mvi:verifyMviDeviceIdentities` (`VerifyJUnitIdentitiesTask`) |
| 5 | `assert_mvi_host_identities.py` | 130 | `DELETE` | `:core:ui:mvi:verifyMviHostIdentities` (`VerifyJUnitIdentitiesTask`) |
| 6 | `assert_play_bundle.py` | 814 | `KEEP` | `release-bundles` & deploy Play bundle identity gate |
| 7 | `assert_store_screenshots.py` | 188 | `KEEP` | `release-bundles` Wear screenshot gate |
| 8 | `assert_wear_transport_gate.py` | 652 | `KEEP` | `android-static-analysis` Wear Data Layer privacy scan |
| 9 | `bump_version.sh` | 126 | `KEEP` | `cut_release.yml` version bumper |
| 10 | `download_kmp_native_evidence.cjs` | 93 | `DELETE` | Single `macos-26` runner eliminates cross-VM artifact transport |
| 11 | `generate_changelog.sh` | 161 | `KEEP` | `github_release_apk.yml` & Play deploy changelog generator |
| 12 | `graphify` | 37 | `KEEP` | Repository Graphify wrapper |
| 13 | `ios_app_results.py` | 149 | `SLIM FOR ios_ui_tests.yml` | Positive XCTest/XCUITest identity & embed log validation only |
| 14 | `ios_app_test_photo.py` | 21 | `DELETE` | Static committed fixture `iosApp/WorkeeperUITests/Fixtures/workeeper-picker.png` |
| 15 | `ios_install_epoch_sync_observer.c` | 155 | `KEEP` | `DYLD` interposer for `ios_ui_tests.yml` sync proof |
| 16 | `ios_replacement_crashes.py` | 323 | `SLIM FOR ios_ui_tests.yml` | 5 crash trials + inlined direct checkpoint/container validators |
| 17 | `ios_replacement_destination.py` | 60 | `KEEP` | `ios_ui_tests.yml` destination readiness wait (DVT timeout fix) |
| 18 | `ios_replacement_mutations.py` | 211 | `DELETE` | Per-CI source-mutating negative-control rebuild loops retired |
| 19 | `ios_replacement_results.py` | 220 | `DELETE` | Cross-job replay court retired; active assertions inlined into `ios_replacement_crashes.py` |
| 20 | `junit_identity.py` | 245 | `DELETE` | `JUnitIdentityVerifier.kt` + `VerifyJUnitIdentitiesTask.kt` in `build-logic` |
| 21 | `kmp_native_cache_key.py` | 38 | `KEEP` | Extended with Xcode build token on macOS (`konan-macOS-kotlin-<v>-xcode-<build>-<targets>`) |
| 22 | `kmp_native_evidence.py` | 491 | `DELETE` | Single `macos-26` runner eliminates cross-job provenance/ZIP replay |
| 23 | `kmp_native_model.py` | 148 | `DELETE` | `KmpVerificationConventionPlugin` (`verifyKmpNativeRoster`, `verifyKmpIosSimulatorTests`, `verifyKmpIosDeviceLinks`) |
| 24 | `listing_drift.py` | 507 | `KEEP` | Play store listing drift guard |
| 25 | `prove_ios_install_epoch_relaunch.py` | 143 | `DELETE` | `ProveIosInstallEpochRelaunchTask.kt` + `IosInstallEpochReceipts.kt` in `build-logic` |
| 26 | `prove_ios_install_epoch_sync.py` | 170 | `SLIM FOR ios_ui_tests.yml` | Direct CLI defaults (`--binary`, `--output`), no `kmp_native_model` dependency |
| 27 | `release_bump_guard.py` | 164 | `KEEP` | `cut_release.yml` bump guard |
| 28 | `release_pr_guard.py` | 150 | `KEEP` | `android_deploy_prod.yml` release PR mergeability guard |
| 29 | `run_ios_app.py` | 394 | `SLIM FOR ios_ui_tests.yml` | Positive + recovery + 5 replacement points only; no `entry`/`empty`/`process` controls |
| 30 | `run_kmp_native.sh` | 49 | `DELETE` | Direct `./gradlew verifyKmpIosSimulatorTests` / `verifyKmpIosDeviceLinks` |
| 31 | `run_smoke_ui_tests.sh` | 51 | `KEEP` | Updated to call `./gradlew :core:ui:mvi:verifyMviDeviceIdentities -PciVerification=true` |
| 32 | `run_with_resource_samples.sh` | 82 | `KEEP` | `android-unit-tests` runner resource sampler |
| 33 | `test_android_gradle_checkpoint.py` | 284 | `DELETE` | Tests deleted `android_gradle_checkpoint.py` |
| 34 | `test_junit_identity.py` | 112 | `DELETE` | Ported to `build-logic/convention/src/test/kotlin/` |
| 35 | `test_kmp_native_cache_key.py` | 51 | `KEEP` | Updated with macOS Xcode build token tests |
| 36 | `test_kmp_native_evidence.py` | 517 | `DELETE` | Tests deleted `kmp_native_evidence.py` |
| 37 | `test_kmp_native_installed_app.py` | 349 | `SLIM FOR ios_ui_tests.yml` | Retain daemon-stop, device-context, and positive embed tests; drop control/replay tests |
| 38 | `test_kmp_native_model.py` | 143 | `DELETE` | Ported to `build-logic` unit + TestKit tests |
| 39 | `test_kmp_native_replacement.py` | 537 | `SLIM FOR ios_ui_tests.yml` | Retain `CrashEvidenceTest` against `ios_replacement_crashes`; drop `MutationArchiveTest` |
| 40 | `test_kmp_native_replacement_destination.py` | 143 | `KEEP` | Tests `ios_replacement_destination.py` |
| 41 | `test_kmp_native_replacement_startup.py` | 240 | `SLIM FOR ios_ui_tests.yml` | Updated only for slimmed `run_ios_app` / `ios_replacement_crashes` signatures |
| 42 | `test_kmp_native_sync.py` | 103 | `SLIM FOR ios_ui_tests.yml` | Updated only if needed for `prove_ios_install_epoch_sync` |
| 43 | `test_kmp_native_transport.cjs` | 124 | `DELETE` | Tests deleted `download_kmp_native_evidence.cjs` |
| 44 | `test_kmp_native_transport.py` | 15 | `DELETE` | Tests deleted `download_kmp_native_evidence.cjs` |
| 45 | `wear_track_decision.py` | 232 | `KEEP` | `android_deploy_wear.yml` track decision gate |

Fixture files:
- `.github/scripts/fixtures/assert_play_bundle/*` (9 files): `KEEP`.
- `.github/scripts/fixtures/kmp_native_attempt_3_toolchains.json`: `DELETE` (only used by `test_kmp_native_evidence.py`).

---

## 6. Verification & Negative-Control Plan

1. **`build-logic` Unit & TestKit Suite (`./gradlew -p build-logic :convention:check --rerun-tasks --no-build-cache`):**
   - `JUnitIdentityVerifier`: pass + RED controls for 0-testcase XML, missing identity, duplicate identity, compensating suite counts (`tests=2` w/ 1 case + `tests=0` w/ 1 case), negative count, unexpected `<skipped>` (plus allowed skip pass), `<failure>` child, `errors != 0`, stale XML older than marker/clock, nested `<testsuite>`, unparseable XML, doubled prefix, and suite/testcase floor below minimum.
   - `StrictJson`: RED on duplicate keys.
   - `VerifyKmpNativeRoster`: RED on missing roster module and extra module with native tests.
   - `IosInstallEpochReceipts`: pass + RED on reused PID, mismatched sha256, wrong UDID path, and duplicate `[ RUN ]` lines.
   - `vtool` parser: RED on `IOSSIMULATOR` platform.
   - TestKit: anti-vacuity proof (run `test -PciVerification=true --build-cache` twice: Run 2 shows `compileJava` `UP-TO-DATE`/`FROM-CACHE`, `:test` executed, and XML `mtime` strictly increased; without `-PciVerification`, Run 2 `:test` is `UP-TO-DATE`), `VerifyJUnitIdentitiesTask` stale XML -> `FAILED`, and `verifyKmpNativeRoster` missing module -> `FAILED`.
2. **Consecutive Anti-Vacuity Proof on Real Repo Modules:**
   - Run `:core:ui:mvi:testAndroidHostTest :core:ui:mvi:verifyMviHostIdentities -PciVerification=true --build-cache` twice consecutively; prove Run 2 skips recompilation via cache while executing the test and verification tasks with refreshed XML timestamps.
   - Run `:core:ui:kit:iosSimulatorArm64Test :core:ui:kit:verifyIosSimulatorTestIdentities -PciVerification=true --build-cache` twice consecutively; prove Run 2 skips recompilation via cache while executing the Native test and verification tasks with refreshed XML timestamps.
3. **Full Local Gates & Protected-Asset Proof:**
   - `actionlint` across `.github/workflows/*.yml`, `python3 -m unittest discover -s .github/scripts -p 'test_*.py' -v`, `python3 documentation/personal_data_gate.py -v`, `git diff --check`.
   - Full Android & macOS PR gates locally, plus SHA-256 verification of all 7 Room schemas, 456 golden PNGs, Detekt/Lint baselines, `docs/index.md`, `docs/_config.yml`, and zero production source diffs.
4. **Hosted Acceptance:**
   - All commits SSH-signed (`verification.verified == true`).
   - Full PR workflow pass on final head (`Build and Unit Tests`, all 3 Linux producers, `KMP iOS kit smoke`, `Release bundle identity`, `Mockup Appearance Gate`).
   - One `workflow_dispatch` proof run of `ios_ui_tests.yml` on the final branch head.

---

## 7. Deliberate Deviations from Prior Setup

1. **`:exportKmpVerificationModel` stays macOS-only:** `KmpLibraryConventionPlugin.registerVerificationExport` returns early off macOS because `KotlinNativeSimulatorTest.executable` and `linkDebugTestIosArm64` live on Apple hosts. Linux runs `:verifyKmpMigrationContracts verifyKmpNativeTargets :verifyKmpNativeRoster`; macOS runs `:exportKmpVerificationModel` as well.
2. **Removed `execute_unit_tests` `workflow_dispatch` input:** Under `-PciVerification=true`, CI test execution is unconditionally non-cached (`UP-TO-DATE` and build-cache disabled), making a separate toggle redundant.
3. **Retained weekly `schedule` in `ui_tests.yml`:** The Monday 05:00 UTC `schedule` trigger (pinned to `dev`) never runs on PRs or `dev` pushes and bounds UI assertion rot at 7 days; kept intact pending maintainer review.
4. **Store-only PR host unit test floor (`386` suites / `3,043` testcases):** Prior repository counts of `3,319+` (`3,403` measured at baseline) included both Wear flavors (`dev` + `store`). On PRs, `android-unit-tests` passes `-PwearUnitTestFlavors=store`, yielding `386` fresh suites (`3,043` testcases across `testDebugUnitTest`, `:core:wear-protocol:test`, and `:app:wear:verifyEmulatorAcceptanceRunner`); `gradle/verification/host-unit-test-floor.json` enforces that exact fresh floor while ignoring stale cross-flavor XML (`ignoreStale = true`). Pushes to `dev`/`master` continue to execute both Wear flavors (~`3,400+` testcases).
5. **Pre-`master` manual dispatch bridge in `ui_tests.yml` (`test_suite: ios`):** Per `wear-release-pipeline.md` Fact F13, GitHub `workflow_dispatch` rejects workflows absent from `master` (HTTP 404 on direct dispatch of `ios_ui_tests.yml` from `ci/fast-pipeline-refactor`). Exposing an opt-in `ios` choice on `ui_tests.yml` (`ios-tests` job with `if: inputs.test_suite == 'ios'`) delegates to `./.github/workflows/ios_ui_tests.yml` at the dispatched ref without affecting `schedule` or `android_deploy_prod.yml`.
6. **120-minute cold-cache timeout ceiling on `kmp-ios-kit-smoke`:** Raised from `45` to `120` minutes because an unpopulated `ios_simulator_arm64` `~/.konan` compiler cache + cold Gradle build cache (before `push` to `dev` warms both caches) takes ~50–85 minutes on the initial PR, while warm-cache execution keeps the ~10–15 minute target.

---

## 8. Receipts

*(To be populated after final local gates and hosted GitHub Actions acceptance.)*
