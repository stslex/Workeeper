# KMP phase 6 — the data layer goes multiplatform

> **Reference and history.** Current requirements live in [database-migrations](../../openspec/specs/database-migrations/spec.md), [workout-data](../../openspec/specs/workout-data/spec.md). See the [contract index](../../openspec/coverage.md) for related behavior.

Phase 6 of the KMP/CMP migration. Independent of the app/UI axis: it touches no composition, no
navigation, no startup path. Android ships continuously; `dev` is cuttable at every commit.

Arc position: 0 release + nav oracle ✅ · 1 Nav3 ✅ · 2 conventions ✅ (#227) · 3 core collapse ✅
(#228) · golden harness ✅ (#229) · 4 extract `app:common` ✅ (#230, #231) · **6 data layer ← this
document** · 5 startup processor (deferred, see "Why 6 before 5") · 7 UI stack to CMP + iosApp.

Everything below headed **measured** was verified against the tree on 2026-08-16 at
`dev@60482a998`. Everything headed **decided** is a choice with its reasoning; everything headed
**deferred** names work this phase deliberately does not do.

---

## Why 6 before 5

Two reasons, one of which pays off on Android alone.

1. **The bundled SQLite driver.** Room 3's `BundledSQLiteDriver` ships one SQLite build instead of
   the per-OEM, per-API-level system one — a class of device-specific bug that stops existing rather
   than being chased. See "The driver decision" for why this phase ports *without* taking that flip,
   and why the flip is a separate, independently revertable commit.
2. **Phase 5 rebuilds the graph, and three `@SingleIn(AppScope)` holders could not survive a second
   one.** That is closed by §1 below, which is shipped ahead of the KMP work because it needs the
   same module edge the conversion needs anyway.

---

## §0 Baseline, measured

| Fact | Value | How |
|---|---|---|
| `core:data:database` src/main | 54 `.kt` / 3472 LOC | `find … -name '*.kt' \| wc -l` |
| …of which touch `android.*`/`java.*` | **5** (9 import lines) | `grep -rn '^import android\.\|^import java\.'` |
| …src/test | 25 files / 122 `@Test`, 21 Robolectric | grep |
| …src/androidTest | 5 files / 28 `@Test`, all `@Regression` | grep |
| …src/testFixtures | 3 files, consumed by **3 modules / 19 files / 192 `@Test`** | grep |
| Migrations registered | **1** (`Migration6`, 5→6); `MIN_SUPPORTED_SCHEMA_VERSION` = 5 | `MigrationsRegistry.kt` |
| Exported schemas | 6 (`1.json`…`6.json`) | `ls schemas/` |
| `core:data:exercise` src/main | 42 files; **6** carry platform imports | grep |
| `core:data:dataStore` src/main | 5 files; Context needed in **1** (`DataStoreProvider`) | grep |
| `core:data:backup:api` src/main | 24 files; **2** platform imports | grep |
| `kotlin.uuid.Uuid` in `core/data` | 83 files; `java.util.UUID` **0** | grep |
| `java.time` in `core/data` | **2** files, 1 of them production | grep |
| `okio` anywhere in the repo *(at this baseline; PR B adds it — see §7)* | **0** | grep |
| Modules on `convention.kmpLibrary` | **1** (`core:core`) | grep |

**Room is already on Room 3** (`androidx.room3` 3.0.0 / `androidx.sqlite` 2.7.0) — no
`androidx.room.*` import remains. The port is KMP-shape, not a Room upgrade.

**Every dependency the conversion needs publishes `iosSimulatorArm64`** — verified by fetching the
Gradle Module Metadata for each, not by assumption:

| Artifact | iosSimulatorArm64 published |
|---|---|
| `androidx.room3:room3-runtime:3.0.0` | yes |
| `androidx.room3:room3-paging:3.0.0` | yes |
| `androidx.sqlite:sqlite-bundled:2.7.0` | yes |
| `androidx.paging:paging-common:3.5.0` | yes |
| `androidx.datastore:datastore-preferences:1.2.1` | yes |

`androidx.paging.PagingSource` lives in **paging-common** (confirmed by listing `classes.jar` inside
the `paging-common` AAR), so the 18 `PagingSource`-returning DAO methods and the 11
`Flow<PagingData<T>>` repository signatures are portable without changing a single consumer import.
The catalog's `androidx-paging-runtime` (Android-only, `paging-runtime-ktx`) is what must move.

---

## §1 The three DataStore stragglers — SHIPPED (PR A)

`BackupPreferencesRepositoryImpl` (`backup_scheduling_prefs`), `RestoreStateRepositoryImpl`
(`restore_state_prefs`), `AppDialogRepository` (`app_dialogs_prefs`). Each was `@SingleIn(AppScope)`
while minting its own `DataStore` via `PreferenceDataStoreFactory.create`, bypassing
`DataStoreProvider`'s static, process-lifetime memoization. Full mechanism, evidence and unit-test
consequences: `documentation/tech-debt.md` → "DataStore singleton bypass" (now ✅ RESOLVED).

**The hard gate — file-path identity — passed, proven from the androidx sources.**
`Context.preferencesDataStoreFile(name)` = `dataStoreFile("$name.preferences_pb")` =
`File(this.applicationContext.filesDir, "datastore/$fileName")`. The extension resolves
`applicationContext` itself, so the direct route and the provider route give the identical `File`.
Same file before and after: a fix, not a migration.

**Proven red first:** 6 tests / 3 failures against the unfixed tree, each throwing the production
`IllegalStateException: There are multiple DataStores active for the same file: …`. Then 8/8 green.

---

## §2 The conversion order is forced, not chosen — measured

`core:data:exercise` imports 78 symbols from `core.data.database` across 30 of its 42 main files, and
`core:data:database` depends on `:core:data:backup:api`. So:

```
backup:api  →  database  →  exercise
```

`core:data:dataStore` is off this chain entirely (nothing in it depends on the other three), so it
converts independently and first — it is the smallest module with a real `expect/actual` in it, which
makes it the right place to meet the toolchain.

**Decided increments, one PR each, each independently shippable and Android-releasable:**

- **A. Stragglers** (shipped) — no KMP, clears the Phase 5 precondition.
- **B. `core:data:dataStore` → KMP** (shipped, see §2.1) — the platform seam is the store *path*, not
  the store.
- **C. `core:data:backup:api` → KMP** (shipped) — 22 files commonMain, 2 androidMain. See §4.
- **D. `core:data:database` → KMP** — the centrepiece. See §3.
- **E. `core:data:exercise` → KMP** — mechanical once D lands, plus the one genuine behaviour change
  in §5.

### §2.1 What PR B settled — including one invariant this repo had recorded backwards

Nine files: `commonMain` holds the entire store surface (`CommonDataStore(Impl)`, `BaseDataStore`,
the assisted `DataStoreProvider`/`Factory`), `androidMain` and `iosMain` hold one class each.

**The seam is an interface, not `expect`/`actual`.** An `expect`/`actual` pair must agree on its
constructor signature, and Android's resolver needs a `Context` while iOS's needs nothing — so
`expect` would have forced Android to reach for a global `Context` holder to satisfy a shape iOS
could also satisfy. `DataStorePathResolver` is an interface with `@ContributesBinding` on the Android
side, the same interface-shaped seam `ResourceWrapper` and `ImageStorage` already use. **Worth
carrying to phase 7: `expect`/`actual` is the wrong tool whenever the platforms differ in what they
need *injected*, which for a UI stack will be most of the time.**

**The Android resolver delegates to `Context.preferencesDataStoreFile` rather than rebuilding the
path.** One definition of where user data lives, owned by the library. Pinned by
`AndroidDataStorePathResolverTest` over all five shipped store names.

**The memoization is a CAS loop, not `ConcurrentHashMap` + `synchronized`** — neither exists in
Kotlin/Native. `kotlin.concurrent.atomics.AtomicReference` over an immutable map (stdlib 2.4.10;
`kotlin.concurrent.Volatile` was already used in `core:core` commonMain as precedent). Losing the
race costs a discarded `DataStore` and nothing else, because DataStore opens its file lazily in
`FileStorage.createConnection()` — an instance that never wins the CAS is never opened and leaks no
file handle. That property is what makes lock-free safe here; it is not a general licence.

**Correction — `@ContributesBinding` DOES work from `commonMain`.** `core:core`'s `AppScope` KDoc
recorded the opposite as an invariant ("every `@ContributesBinding(AppScope::class)` SITE must live
in an Android-compiled source set — never `commonMain`/`iosMain`"), with the reason "those
annotations require the Metro compiler plugin, which `core:core` does not apply" — and `core:core`
**does** apply it, since phase 3. Measured: `CommonDataStoreImpl` is `@ContributesBinding` in
`commonMain` and `:app:app:assembleDebug` resolves it; **mutation M-CM1** (delete the annotation)
reds with `[Metro/MissingBinding] No binding found for CommonDataStore`, so the green is real rather
than a pass over an unrequested binding. The mechanism is mundane — `commonMain` sources are part of
the Android compilation, which is where the plugin runs. KDoc corrected in place. The same
mechanism makes a contribution SITE in `iosMain` **inert, not an error**, while no iOS composition
root exists: no Android compilation sees it, so nothing aggregates it and nothing fails.

**This is the single most load-bearing finding here for phase 7.** Had the recorded invariant been
believed, every feature's `Store`/handler/mapper binding would have been forced into `androidMain`
during the CMP conversion, which would have made the shared UI layer un-shareable in exactly the way
the migration exists to avoid.

Two smaller traps, both of which cost a run here.

**Robolectric's sandbox does not cover property initializers.** Under the tech.apter JUnit 5 bridge
the Robolectric environment is installed around `@BeforeEach` and `@Test`, but **not** around
construction of the test instance. So

```kotlin
private val context = ApplicationProvider.getApplicationContext<Application>()   // dies
```

fails with `IllegalStateException: No instrumentation registered! Must run under a registering
instrumentation` — an error that reads like a broken subject rather than a misplaced call. Acquire
the context in `@BeforeEach`. Every existing Robolectric test in this repo happens to do that
already, so the rule was invisible until a new one did not. **Phase 7 converts many Robolectric
tests; expect to meet this.**

**And the meta-lesson attached to it:** that failure mode made a *mutation* look like it worked. The
new path test was red for this reason before it was ever green, so its first "mutation reds it" run
proved nothing — the mutation and the bug produced the same two failures. Establish the green
baseline for a NEW test before mutating it, not just for the code under test. Fixed, then re-proven
green → red → green.

**iOS:** `NSFileManager.URLForDirectory(…)` takes an `NSError` out-parameter whose `CPointer` type
drags `@ExperimentalForeignApi` into the file. The list-returning
`URLsForDirectory(directory, inDomains)` is pure Foundation and needs no opt-in.

**A third trap, from the persistence gate: tear a DataStore generation down with `cancelAndJoin`,
never a bare `cancel`.** DataStore drops the file from its process-global `activeFiles` set inside
an `invokeOnCompletion` handler on that scope's `Job`
(`SimpleActor.init` → `DataStoreImpl.onComplete` → `StorageConnection.close`), which runs when the
job *completes*, not when `cancel` returns — its `Dispatchers.IO` children keep it Cancelling while they unwind. Opening the next
generation over the same file without joining races that removal and trips
`check(!activeFiles.contains(path))` (`FileStorage.kt:52`) — "There are multiple DataStores active
for the same file". It made `CommonDataStorePersistenceTest` flake red on a loaded CI runner while
staying green locally; the same join is required in `@AfterEach` before `file.delete()`.

**`DataStoreProvider`'s `open` class and `open dataStore` property are that gate's test seam, not
an extension point.** The companion's CAS memo is process-lifetime by design and so cannot express
"a second process", so `CommonDataStorePersistenceTest` subclasses the provider
(`GenerationProvider`) to substitute a generation-scoped `DataStore` over one file and simulate
process death. Production code must not subclass it. The subclass's base constructor still
memoizes a store under a throwaway name (`hs6_super_ignored`, via a `ThrowawayPathResolver`),
which costs nothing — DataStore opens its file lazily and that base store is never read.

---

## §3 What `core:data:database` needs, and the four gaps that are not in the plan

The Room half is well-understood and small: an `expect object AppDatabaseConstructor :
RoomDatabaseConstructor<AppDatabase>` in commonMain, `@ConstructedBy` on `@Database`, and the
replacement of **15** reflective `AppDatabase::class.java` builder sites *(PR D re-measured: 15
reflective plus a 16th already in the Room-3 KClass form — the spec's per-set split undercounted
src/test by one; the testFixtures site had become a database-test one with #235)* with the generic
`Room.databaseBuilder<AppDatabase>(…)` form. ~~Room KMP also requires `setQueryCoroutineContext(…)`,
which is currently set nowhere.~~ *(Dated by PR D: not for an Android-only builder — see §9.)*
Only 5 of 54 main files move to `androidMain`: `AppDatabaseFactory`
and the three-file `snapshot/` package (which uses `android.database.sqlite.SQLiteDatabase` directly,
twice, deliberately outside Room), plus `WorkoutExportMapper`'s `java.time.Instant` *(PR D: taking
the java.time rider first made the mapper commonMain-clean — androidMain ended at 4 files)*.

The four gaps below are **not** in the phase plan as handed over, and each is load-bearing.

### 3.1 `testFixtures` does not exist on KMP — 192 tests hang off it

`core:data:database` is the repo's only `testFixtures` producer. Its 3 files (`RepositoryTestEnv`,
`PrRuleFixture`, `PrRuleDbSeeder`) are consumed by `core:data:exercise` (17 files, 184 `@Test`),
`feature:exercise-chart` (1 file, 4) and `feature:exercise` (1 file, 4) — **19 files, 192 `@Test`
total**. Phase 2
measured `testFixtures { }` as an unresolved reference on the AGP-KMP DSL.

**Decided, and shipped as PR D's first commit:** re-home them into `core:data:database-test`, the
sibling that already exists for exactly this purpose — no fourth module. It lands green *before* the
plugin swap, so no bisect point has 192 uncompilable tests.

The fixtures **keep their Kotlin package** (`…core.data.database.testfixtures`) even though the host
module's Gradle namespace is `…database_test`. Kotlin package ≠ Gradle namespace — the move-mechanic
phase 4 used to relocate the composition root — so all 19 consumer files keep their import lines
verbatim and the commit is a build-graph edit rather than a source rewrite.

Verified by running the affected suites, with the counts printed rather than assumed:
`core:data:exercise` 19 classes / 212 tests, `feature:exercise` 9 / 113, `feature:exercise-chart`
8 / 64, `core:data:database` 24 / 122 — **511 tests, 0 failures**. `core:data:database`'s own count
is unchanged from the §0 baseline, so removing its `testFixtures` source set dropped none of its
tests. No dependency cycle: its own tests never used the fixtures (grep).

**A seventh zero-input gate, found by the move.** detekt flagged an `ImportOrdering` violation in
`PrRuleDbSeeder.kt` *the moment it landed in `src/main`* — a violation that had always been there.
detekt's source resolution is `src/main` + `src/test`, and **`src/testFixtures` is neither**, so
those three files (354 lines) had never been detekt-checked in their entire existence. The gate was
green over them because it never saw them. Nothing else in the repo produces `testFixtures`, so the
hole closes completely with this move — but the shape is worth remembering: **a source set that no
convention names is a source set no gate covers.**

### 3.2 The KMP convention has no device-test variant, and CI would not notice

`KmpLibraryConventionPlugin` never calls `withDeviceTest` — so a KMP module today has no
`androidDeviceTest` source set and no `androidDeviceTestRuntimeClasspath`. `core:data:database` has
**5 instrumented classes / 28 `@Test`**, including the only `MigrationTestHelper` suite.

Phase 4 already wrote the diagnosis down at
`ConfigureInstrumentedSuiteGate.kt` → `ANDROID_TEST_ASSEMBLE_TASKS`: CI runs
`./gradlew assembleDebugAndroidTest`, the AGP-KMP APK task is `assembleAndroidDeviceTest`, and
"the first instrumented-test module to convert needs an `assembleDebugAndroidTest →
assembleAndroidDeviceTest` alias in the KMP convention … That alias belongs with the conversion that
needs it." **`core:data:database` is that module.** Without the alias the APK is never built, the
classpath gate never runs, and the 28 tests vanish from CI **green** — the arc's recurring failure
shape, pre-identified.

**Decided:** the alias lands in PR D and is proven in both directions (task graph present/absent via
`--dry-run`, and the suite counted before and after).

### 3.3 The instrumented source directory name is load-bearing

The gate scans exactly `src/androidTest/kotlin`, `src/androidTest/java`, `src/androidDeviceTest/kotlin`.
The older KMP spelling `src/androidInstrumentedTest` is **absent** — and `detekt.yml`'s own excludes
still mention it three times. Landing instrumented sources under the wrong name makes
`detektAndroidTestSuite` go NO-SOURCE and `verifyInstrumentedSuiteClasspath` report *0 instrumented
source files* and **pass**: the exact vacuous green the gate exists to prevent.

**Decided:** `src/androidDeviceTest/kotlin`, and PR D prints the input count both tasks saw.

### 3.4 `detekt.yml` has zero `androidDeviceTest` excludes

Measured: `androidDeviceTest` appears **0** times in `detekt.yml`, while `androidHostTest` appears on
12 lines. Every rule whose excludes were hand-extended for KMP host tests will judge
`src/androidDeviceTest` as production code — backtick test names trip `FunctionNaming`,
`TooGenericExceptionCaught` fires, and so on. Adding device tests reds detekt for reasons unrelated
to the tests.

**Decided:** extend the excludes in PR D, in the same commit as the source-set move.

### 3.5 `RoomLibraryConventionPlugin` cannot be applied to a KMP module as written

It adds `room-compiler` to the configuration literally named `ksp` and `room-testing` to
`androidTestImplementation`. Neither exists on an AGP-KMP module; the measured spellings (probe P7)
are `kspAndroid` / `kspIosSimulatorArm64` and `androidDeviceTestImplementation`. It also adds the
Android-only `androidx-paging-runtime` unconditionally.

**Decided:** the convention gains a KMP branch rather than a forked plugin, so a single plugin id
keeps describing "this module uses Room" — and `paging-runtime` becomes `paging-common`.

Consequence for every consumer's `plugins { }` block: `alias(libs.plugins.convention.kmpLibrary)`
MUST be declared BEFORE `alias(libs.plugins.convention.roomLibrary)`. The Room convention branches
on which base convention is already applied to pick configuration names — `kspAndroid` /
`kspIosSimulatorArm64` + `androidDeviceTestImplementation` on the KMP branch versus `ksp` +
`androidTestImplementation` on the classic one — so reordering silently takes the wrong branch.

---

## §4 `backup:api` is not interface-only — correction to the plan

The plan lists it among the "clean non-UI modules". Measured, it is 22 of 24 files clean and **two
Android/JVM types sit in its public API**:

- `java.io.File` — `BackupStorage.uploadBackup(dbFile: File, …)` / `downloadBackup(…, target: File)`.
- `android.net.Uri` — `RecoveryDiagnosticsExporter`, twice.

Nine modules depend on `backup:api`, so changing these is a nine-module ripple. At the §0 baseline
there was no okio in the repo to change them *to*; PR B puts `okio.Path` on the graph (§7), so the
remaining cost is the signature change alone.

**Decided, and shipped in PR C:** the pure surface (models, errors, results, `BackupPreferences`,
`BackupSchedule`, the restore contracts — the part Phase 7's settings UI needs from commonMain) goes
to `commonMain`; `BackupStorage` + `RecoveryDiagnosticsExporter` stay in `androidMain` until a real
iOS backup implementation makes the right shape observable rather than guessed. Inventing `expect`
wrappers for a platform with no implementation would be speculative API churn across nine modules.
`okio.Path` is the obvious eventual candidate for `File` (okio is on the graph from PR B), but
`android.net.Uri` has none: it is a SAF handle, and iOS shares documents by a different model.

**Split measured: 22 files commonMain / 2 androidMain.** The whole module has exactly four external
imports — `android.net.Uri`, `java.io.File`, `Flow`, `StateFlow` — and **zero** references to
`core:core`, whose `implementation` dependency it had declared and never used. Dropped.

**A KMP module with no androidx dependency cannot resolve library-contributed lint issue ids — and
that is a hard error.** `backup:api` ended the conversion depending on `coroutines-core` alone, and
`:core:data:backup:api:lintAndroidMain` then failed with

```
lint-rules/lint.xml:126: Error: Unknown issue id "FragmentTagUsage" [UnknownIssueId]
```

`FragmentTagUsage` ships in **androidx.fragment's own lint registry**, not in lint's built-ins, so it
resolved only while the module transitively saw androidx — which, as a classic Android library, it
always did via the convention's blanket `implementation` deps. Strip those and the shared `lint.xml`
becomes unparseable *for that module*.

Fixed at the root rather than suppressed: the entry is **deleted**, because this repo has **zero**
Fragments (grep across all Kotlin and Gradle sources returns nothing — it is Compose + Nav3), so the
check could never fire. Disabling `UnknownIssueId` instead would have blinded the whole repo to real
typos in that file, and adding an androidx dependency to satisfy a lint id would be absurd.
`ValidFragment` and `CommitTransaction` sit adjacent in the same file and are lint built-ins, so they
resolve everywhere and stay. Verified after the fix on all three shapes: the stripped KMP module, the
androidx-carrying KMP module, and `:app:app`.

**Phase 7 will meet this repeatedly**, because converting a module is exactly what strips its
accidental androidx closure. The failure names the lint id, not the missing dependency, so it reads
as a config error rather than a conversion consequence. If another library-contributed id turns up in
`lint.xml` later, delete it or move it behind the module that owns the dependency — do not reach for
`UnknownIssueId`.

**Correction to the convention's own guidance, found here.** `KmpLibraryConventionPlugin`'s KDoc says
a module with no host tests opts out per-module with
`failOnNoDiscoveredTests.set(false)`. Measured: **not needed when the source set is absent
entirely** — `testAndroidHostTest` is then `NO-SOURCE` and never runs, so the flag never applies.
`backup:api` builds green without the opt-out. The flag matters only when `androidHostTest` sources
exist but discover no tests. Phase 7 converts modules with no host tests; do not paste in dead
config on the strength of that KDoc. (This spec briefly carried the same wrong claim, written into a
build script comment before it was probed.)

---

## §5 `core:data:exercise` — the plan's "domain layer" does not exist

**Correction.** The plan converts "the domain layer of `core:data:exercise`", described as measured
clean — zero `android.*` under `domain/`. Measured: **`core/data/exercise` contains no `domain/`
directory, and neither does any module under `core/data/`.** Domain layers in this repo live in
`feature/<name>/domain/` (148 files across 14 modules). The "zero `android.*` in `domain/`"
measurement was taken over **zero files** — the green-over-no-inputs shape §4 of the phase brief
warns about, occurring inside the brief itself.

What is actually there: 42 files, 6 with platform imports — but those 6 are the three paged
repository *interfaces* and their impls, i.e. the module's whole public surface. 15 of the 16
platform imports are `androidx.paging`, which is portable (§0). The 16th is the real one:

```kotlin
} catch (_: SQLiteConstraintException) {   // ExerciseRepositoryImpl.saveItem
    return@transition SaveResult.DuplicateName
}
```

`android.database.sqlite.SQLiteConstraintException` here is **control flow, not a type name**: the
duplicate-name branch exists only because that exception is thrown. Under a Room 3 driver the
constraint violation arrives as a different type, the `catch` silently stops matching, and the
exception escapes — a behaviour change with no compile error.

**Decided:** PR E converts this catch to the driver-level `androidx.sqlite.SQLiteException` with a
constraint-code check, gated by a test that inserts a duplicate name and asserts
`SaveResult.DuplicateName` — written red against the converted code first.

Also measured and to be dropped in PR E: `core:data:exercise` declares `androidx.compose.runtime` +
the Compose BOM with **zero** Compose usages, and `androidx.room3:room3-runtime` with **zero** Room
references. Sizing this module from its build script overstates its coupling.

---

## §6 The driver decision — decided

**The artifact is multiplatform; the driver classes are not** — and the distinction decides how the
dependency is wired. `androidx.sqlite:sqlite-framework` 2.7.0 publishes `androidJvm`, `iosArm64` and
`iosSimulatorArm64` variants (verified from its Gradle Module Metadata), but each target exposes a
different driver: the `-android` variant carries `AndroidSQLiteDriver`, while the
`iosSimulatorArm64` klib carries **`NativeSQLiteDriver`** and no `AndroidSQLiteDriver` at all
(verified by reading the published klib). So `sqlite-framework` must be declared per source set, not
in `commonMain`, and no arrangement gives Android's framework driver to iOS.

Converting to KMP therefore does **not** require changing which driver *Android* uses. Two options
existed:

- **(a)** `BundledSQLiteDriver` everywhere — the uniform-SQLite payoff.
- **(b)** `AndroidSQLiteDriver` in `androidMain`, and on iOS either `NativeSQLiteDriver` (same
  artifact, system SQLite) or `BundledSQLiteDriver` — zero Android behaviour change either way.

**Decided: port on (b), then flip to (a) as its own commit with its own gate.** The bundled driver is
a *different SQLite build* from the framework one; that is the point and also the risk.
`SessionDao`'s recent-sessions query already documents avoiding `ROW_NUMBER()` because minSdk 28
ships SQLite 3.22,
which is direct evidence that this codebase's SQL is written against the system SQLite version.
Fusing the flip into the port makes a SQLite-behaviour regression and a source-set regression
indistinguishable under bisect, and makes the safe half unrevertable without the risky half.

**Post-flip, on the shipped tree** — production `buildAppDatabase` calls
`setDriver(BundledSQLiteDriver())`:

- One SQLite build (**3.50.x**) on every device instead of the per-OEM, per-API-level system one.
  The main-db and WAL file formats are frozen, so existing installations open unchanged.
- The `snapshot/` package still opens the same file through framework SQLite
  (`android.database.sqlite`) for its pre-migration peek and checkpoint. That cross-library interop
  against one file is deliberate; its paths are exercised by the recovery flow, not by the builder.
- **Dates the `ROW_NUMBER()` reason above.** A `ROW_NUMBER() OVER (PARTITION BY …)` rewrite of
  `SessionDao`'s `PR_BATCH_SQL` (which returns every eligible candidate per exercise, grouped for
  the consumer's `.first()`) IS available under the bundled driver; the remaining constraint is
  that any such rewrite must retain device coverage, because Robolectric host tests run a different
  SQLite engine. Not minSdk 28.
- The driver is per source set: the Room convention adds `androidx-sqlite-bundled` to
  `androidMainImplementation` only (`iosMain` gets a driver dependency the day an iOS composition
  root builds a database, not before). Robolectric HOST tests cannot use bundled — its android
  variant carries Android-ABI natives only and dies with `UnsatisfiedLinkError` on a desktop JVM
  (measured) — so a module whose host tests build databases pins
  `androidHostTestImplementation(libs.androidx.sqlite.framework)` itself and stays on
  `AndroidSQLiteDriver`, as `core:data:database` does.

**The migration suite is the gate for the flip**, per the phase brief, and Robolectric is not
admissible as its oracle: `AtomicRollbackDeviceTest`'s class KDoc records Robolectric giving a false
**negative** on transaction rollback *twice*. Evidence for the flip will be the instrumented
`AppDatabaseMigrationTest` (real `MigrationTestHelper`, real device) run under both drivers, plus a
5→6 migration applied to a real v5 database on device under the bundled driver.

**Answer the schema question by measuring, not by reading.** The temptation is to reason about what
Room folds into `identityHash` by reading `room3-compiler` — that was tried here and is a poor use of
effort, because the question has a one-command empirical answer: point `room.schemaLocation` at a
temp directory, build the KSP task, and `diff` the generated `6.json` against the committed one. A
byte-identical file settles it; a diff shows exactly what moved. Prefer this shape of check for every
"does X perturb generated output?" question in phase 7 — regenerate and diff beats inferring from
processor source, and it cannot be wrong about the version actually pinned.

**Schema-hash hazard to carry into PR D:** `6.json`'s `identityHash` must not move. Any incidental
change to an entity, column or index declaration during the port silently invalidates
`runMigrationsAndValidate` and would need a new migration for shipped users. The 9-name
`EXPECTED_V6_TABLES` set in `AppDatabaseMigrationTest` is a hand-maintained mirror of
`6.json` and will not self-correct.

---

## §7 Deferred, with reasons

- **`java.io.File` → okio.** The data-layer surface is 9 main-source files, three with `File` in
  *public interface signatures* spanning `backup:api`, `database`, `google-drive` and
  `feature:recovery` — a multi-module API break, larger than it looks, exactly as the brief allowed
  for. Filed, not forced.

  **But the dependency half of that cost disappears in PR B, and this is worth knowing before anyone
  re-prices the rider.** okio had 0 occurrences at the §0 baseline, yet the commonMain DataStore API
  is `PreferenceDataStoreFactory.createWithPath(produceFile: () -> okio.Path)` — read from the
  `datastore-preferences-core` 1.2.1 sources; the `() -> File` overload is `jvmAndroidMain`-only. So
  converting `core:data:dataStore` brings okio into the graph as a *requirement of DataStore on KMP*,
  not as a choice. After PR B the remaining cost of the `File` rider is purely the nine-module
  signature change, with no new third-party dependency to justify.
- **`java.time` → kotlinx-datetime.** The rider is real but almost entirely outside this phase: of
  **16** files (not 15 — one uses fully-qualified `java.time.LocalDate` with no import, so every
  import-based sweep, including this brief's, misses it), **14 are `feature:exercise-chart`** and
  belong to Phase 7. `core/data` has 2, one of them production: `WorkoutExportMapper`'s
  `Instant.ofEpochMilli(epochMs).toString()`. That single line is taken in PR D; the rest is Phase 7's.
  Helpfully, there are **zero** `DateTimeFormatter` uses repo-wide — locale formatting already lives
  behind `ResourceWrapper` — so no formatter port is implied.
- **The silent flow `onError`.** Measured and written up in `documentation/tech-debt.md`; not fixed
  here. It is in `core:core`, outside this phase's layer, and cannot be gated in both directions
  without a logging seam that does not exist. **It matters to this phase as a risk, not a task:** 21
  of 22 production flow collections report nothing, so a data-layer conversion that changes flow
  error shape produces screens stuck on default state with no signal in logcat, Crashlytics, or CI.
  Every increment here must assert observable effects, never the absence of an exception.

---

## §8 Notes for Phase 7, which reads this

- **Metro contributions work from `commonMain`** (§2.1, measured with a reddening mutation). The
  invariant this repo had written down said otherwise and was wrong; believing it would have pinned
  every feature binding to `androidMain` and defeated the point of a shared UI layer.
- **Prefer an injected interface over `expect`/`actual` whenever the platforms differ in their
  dependencies**, not just their implementations (§2.1). `expect`/`actual` classes must agree on
  constructor shape, which pushes Android toward global holders for things it should be injecting.
- **Aliases are the KMP tax, and they are per-task.** `testDebugUnitTest`, `assembleDebug`,
  `lintDebug` already exist in the convention; `assembleDebugAndroidTest` arrives in PR D. Phase 7
  needs one more that nothing has needed yet: **CI runs `verifyPaparazziDebug` unconditionally and
  the KMP convention registers no such task**. 13 modules apply the golden gate. That is the same
  vanish shape, already loaded.
- **A KMP module silently loses everything `configureKotlinAndroid` provides** — BuildConfig, the
  `local.properties` → BuildConfig injection, core-library desugaring, the four blanket
  `implementation` deps, Robolectric/mockk/androidx-test on the unit-test classpath, and the
  `-Xjvm-default=all` / `-XXLanguage:+PropertyParamAnnotationDefaultTargetMode` flags. `core:core`
  re-added two by hand. Phase 7 converts ~30 modules; budget for this per module.
- **The pre-commit hook did not see moved files, and phase 7 is mostly moves.** `.githooks/pre-commit`
  selected Kotlin files with `--diff-filter=ACM`; git reports a MOVED file as `R`, so a commit that
  only relocates sources printed "No Kotlin files changed" and skipped detekt entirely. Measured on
  the fixture-re-home commit: three `.kt` files, `ACM` returned nothing. Fixed to `ACMR` and proven
  both ways with a live staged rename. Phase 7 relocates ~738 files — without this, essentially none
  of that work would have been detekt-checked before CI.
- **Converting a module strips its accidental androidx closure, and the shared `lint.xml` notices.**
  A library-contributed lint issue id (one shipped in an androidx artifact's own lint registry rather
  than lint's built-ins) becomes `Unknown issue id … [UnknownIssueId]` — a hard `lint` failure —
  the moment a module stops depending on the artifact that contributed it. Hit in §4 with
  `FragmentTagUsage`. Delete the dead id; never reach for `UnknownIssueId`.
- **Robolectric on KMP needs three things the convention does not give you** (the two deps plus
  `junit.platform.launcher.interceptors.enabled`), and it is a per-module concern by design. 21 of
  25 database unit tests and 16 of 20 exercise tests are Robolectric-gated. Add a fourth thing:
  **never call `ApplicationProvider` from a property initializer** — the sandbox does not cover
  instance construction (§2.1).
- **`failOnNoDiscoveredTests` diverges**: Gradle's default `true` on KMP, explicitly `false` on the
  Android convention. Tests moved to a `commonTest` source set — which the convention neither creates
  nor wires — will red rather than vanish. That is the good direction, but the cause is not obvious.
  A module with NO host-test sources at all needs no opt-out, contrary to the convention's KDoc
  (§4): the task is `NO-SOURCE` and the flag never applies.
- **Two KDoc claims in this area are already wrong.** `KmpLibraryConventionPlugin`'s class KDoc names
  a sibling module `core:core-android` that Phase 3 deleted, and a `detekt.yml` comment attributes the
  KMP detekt `source.setFrom` to `core/core/build.gradle.kts`, which has no detekt block at all.
  Verify against code.
## §9 What PR D measured (lands with PR D)

Everything below was found by the conversion itself; each is load-bearing for phase 7's ~30
module conversions.

- **The connected-run alias is the FIFTH silent vanish.** §3.2 pre-diagnosed
  `assembleDebugAndroidTest → assembleAndroidDeviceTest`; converting the first instrumented module
  surfaced its twin: `ui_tests.yml` invokes `connectedDebugAndroidTest` literally, so the assemble
  alias alone builds a device-test APK the weekly suite never runs. Both aliases live in
  `KmpLibraryConventionPlugin.registerCiAliases`, literal task names on purpose — an AGP rename must
  fail graph construction loudly. `withDeviceTest` is unconditional (classic-AGP parity); an empty
  KMP device-test APK runs green under the annotation filter, so source-less modules cost nothing.
- **Room-KMP does not put schemas on the device-test APK.** All 7 MigrationTestHelper tests failed
  on device (`FileNotFoundException … Missing file: …/5.json`): the classic integration's
  androidTest-assets copy has no KMP counterpart. Fix in the Room convention's KMP branch via the
  variant API (`deviceTests…sources.assets.addStaticSourceDirectory(schemas)`) — **which is null
  until `androidResources.enable = true`**; AGP-KMP defaults the entire asset pipeline off.
- **Room 3 schema export is write-on-diff.** The processor writes into the plugin's `schemaOutput`
  only when the generated schema differs from `schemaInput` (= the committed `schemas/`), so a
  production build can never silently rewrite `schemas/`. The §6 gate ran as prescribed:
  schemaInput redirected to an empty dir (out-of-tree init script overriding the KSP task's
  processorOptions), fresh 6.json exported, byte-identical, identityHash unchanged.
- **`withTransaction {}` → `useWriterConnection { it.immediateTransaction {} }`** (the Room KMP
  migration guide's documented equivalent) — and the nesting order is load-bearing.
  `provideDbTransitionRunner` nests `coroutineScope` INSIDE `immediateTransaction`, so the receiver
  `block` inherits the transaction context and any `async {}` children participate in the SAME
  transaction, i.e. rollback semantics identical to the former `withTransaction`. Hoisting
  `coroutineScope` outside the transaction silently breaks child-write rollback, and both orderings
  compile. Verified by the atomicity probe in `AtomicRollbackDeviceTest`.
- **room3-runtime 3.0.0's `useWriterConnection` already calls `invalidationTracker.refreshAsync()`
  internally** (verified in its bytecode), so the port deliberately added NO manual refresh after a
  write. `InvalidationDeviceTest` is the end-to-end oracle for that: androidDeviceTest, file-backed
  `invalidation_probe.db`, `TIMEOUT_MS = 5_000`, one positive (a write through the ported
  `DbTransitionRunner` re-emits a collected `tagDao.observeAll()` Flow) and one known-negative
  (with no write the Flow must NOT re-emit). Robolectric is not a valid oracle for invalidation /
  Flow re-emission, same as for transaction rollback.
- **KSP2 KMP configuration names**: `kspAndroid` / `kspIosSimulatorArm64` feed tasks
  `kspAndroidMain` / `kspKotlinIosSimulatorArm64`; room3's KMP integration matches `KspAATask` by
  name and attaches its argument provider — KSP2-aware out of the box.
- **`NO_ACTUAL_FOR_EXPECT` suppression is neither needed nor allowed.** The metadata compilation
  does not demand an actual for `expect object AppDatabaseConstructor`; the platform compilations
  get Room's generated ones. `NoActualForExpectSuppressionRule` (already in lint-rules) fires on
  the suppression — write the expect bare.
- **First KMP device APK depending on an Android-convention AAR fails
  `checkAndroidDeviceTestAarMetadata`** ("requires core library desugaring") — the KMP convention
  now mirrors `configureKotlinAndroid`'s repo-wide desugaring (flag + `desugar_jdk_libs`).
- **Lint does not classify KSP output as generated on KMP.** `checkGeneratedSources = false` is
  honored on classic modules; on the converted module a consumer with `checkDependencies = true`
  red 1087 RestrictedApi + 6 SyntheticAccessor, all under `build/generated`, none in handwritten
  code. Encoded in `lint.xml` as per-issue `**/build/generated/**` ignores (M-LINT1: breaking the
  path brings all 1093 back; reverted).
- **`src/androidTest` was never full-detekt-checked on classic modules** (default detekt sources
  are src/main + src/test). The KMP source-set model brings device tests under the full ruleset for
  the first time — two pre-existing `Wrapping` violations surfaced in `AtomicRollbackDeviceTest`
  and are fixed here. Phase 7's conversions will surface more of these; they are findings, not
  regressions.
- **Reified-builder inference**: `Room.databaseBuilder<T>(context, name)` compiles on Android
  before `@ConstructedBy` exists (reflective fallback), so builder-site rewrites can precede the
  conversion commit — but a bare `ApplicationProvider.getApplicationContext()` argument no longer
  anchors inference once `Class<T>` is gone; pin as `getApplicationContext<Application>()`.
- **`setQueryCoroutineContext` stays unset** (correction to §3's list): the Android builder runs
  without it, adding it would change which context Room queries run on — not "the port only" — and
  nothing constructs a database off-Android until phase 7's iOS composition root, which is where
  it belongs, next to the driver choice for iOS.
- `String.toByteArray(Charsets.UTF_8)` is JVM-only; commonMain uses `encodeToByteArray()` (one
  site). `kotlin.time.Instant.toString()` measured byte-identical to `java.time` for every
  epoch-milli input class — the §7 java.time rider's production line is taken with zero new
  dependency, which also moves `WorkoutExportMapper` to commonMain: androidMain is 4 files, not 5.

## §10 What PR E measured (lands with PR E)

- **`androidx.sqlite.SQLiteException` is `actual typealias … = android.database.SQLException` on
  Android** (read from the 2.7.0 sources jar). One common catch therefore covers the framework
  driver's `SQLiteConstraintException` (a subtype), the bundled driver's own throw, and iOS's
  native actual — §5's planned seam dissolved into a plain import. The bundled driver's UNIQUE
  violation renders as `Error code: 2067, message: UNIQUE constraint failed: <table>.<column>`
  (measured on device via the red-first run); the constraint check gates on the one string both
  engines emit, because the common type carries no code field.
- **`core:data:exercise` is the repo's first zero-androidMain KMP module** — all 42 production
  files commonMain. The §5 prediction held: the paging surface ports untouched on `paging-common`,
  and after the catch fix nothing platform-typed remained. Two JVM-isms surfaced only at the KMP
  compile: `System.currentTimeMillis()` (8 sites → `kotlin.time.Clock`) and the exception import.
  A new `androidx-sqlite` (base) catalog alias supplies the driver-agnostic API to modules that
  talk about SQLite without choosing an engine.
- **The second conversion rode the first's rails**: device-test component, both CI aliases,
  desugaring, detekt device globs, suite gate — nothing new was needed. The per-module cost §8
  budgets for phase 7 held at: build-script rewrite + Robolectric trio + interceptor property.
- **`setup-hooks.sh` copied instead of configuring.** It cp'd `.githooks/pre-commit` into
  `.git/hooks/` — so a clone that never ran it had NO hook (found when a red detekt and a passing
  commit coexisted in one session), and a clone that ran it before #235 still carries the
  rename-blind ACM filter. The script now sets `core.hooksPath = .githooks`, which is what
  CLAUDE.md had claimed all along; hook fixes henceforth deploy with `git pull`.
- **§7 riders closed out**: java.time discharged for phase 6 (production core/data clean; 1 test
  file kept deliberately as a cross-library oracle; the 14 exercise-chart files are Phase 7's).
  File→okio re-priced: dependency cost now zero (okio transitive since #233), remaining cost a
  7-module signature ripple — and urgency DOWN, since every File-typed surface now sits in an
  androidMain no common code is blocked by. Still deferred until a real iOS backup implementation
  makes the right shape observable; `android.net.Uri` still has no common analogue.
- **The §7 visual-gate side-track was deliberately not taken**: no KMP module applies paparazzi
  until phase 7 converts the first golden module, so the `verifyPaparazzi*` alias cannot be proven
  in either direction yet. `KmpComposeLibraryConventionPlugin` therefore wires neither the
  Paparazzi plugin nor the golden gate: the KMP-aware gate variant and the `verifyPaparazziDebug`
  alias land with the first golden-module conversion, which is the change that can red them. An
  alias that cannot red is a comment; it stays with the conversion that needs it.
