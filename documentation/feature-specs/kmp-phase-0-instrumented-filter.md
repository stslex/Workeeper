# The instrumented suite selector becomes a gate

> **Reference and history.** Current requirements live in [platform-verification](../../openspec/specs/platform-verification/spec.md). See the [contract index](../../openspec/coverage.md) for related behavior.

A carry-over fix from KMP phase 3, done before phase 4 so the navigation oracle is trustworthy
while the composition root moves.

---

## 1. One hole, two opposite signs

`ui_tests.yml` selects its smoke and regression suites by passing
`-e annotation io.github.stslex.workeeper.core.ui.test.annotations.{Smoke,Regression}` to the
instrumentation runner. Two different mistakes break that selection, in opposite directions, and
**neither produces a failing run**.

| sign | precondition | what happens | visible symptom |
|---|---|---|---|
| **Over-inclusion** | annotation class NOT on the test APK's classpath | androidx.test's `TestRequestBuilder` silently DROPS the filter and runs everything | none — extra runtime, mislabeled coverage |
| **Under-inclusion (a vanish)** | annotation class IS on the classpath, test carries no annotation | the filter applies and excludes the test from *both* suites | **none at all** — the test never runs |

Phase 3 found and registered the first. The second was found while fixing it, and had never been
noticed, because the only evidence of a test that never runs is a number nobody had reason to
distrust.

### 1.1 The state of the repo when this started

| module | test-utils on `debugAndroidTestRuntimeClasspath` | suite annotation | effect |
|---|---|---|---|
| `core/ui/kit` | ✗ | none on 5 `@Test` | ran in BOTH suites |
| `feature/app-dialogs/impl` | ✗ | none on 10 `@Test` | ran in BOTH suites |
| `core/ui/mvi` | ✓ | none on 1 `@Test` | ran in **NEITHER** suite |

The third was proven by arithmetic before it was proven by a gate. The pre-fix `@Regression` suite
collected **79**; the annotated set is **64** (app:app 35 + core:data:database 28 +
all-exercises 1 method-level); the two unfiltered modules contribute **15**. 64 + 15 = 79 exactly,
which leaves no room for `core:ui:mvi`'s test in either total.

What that test asserts is not incidental: `AppFeatureScopeTest` pins that a root-mounted
`AppFeature` resolves its Store at the host Activity's `ViewModelStore` — the scope invariant
`StoreRetentionTest`'s isolation mutation is built on. It was unverified in CI for its whole life.

---

## 2. The gate

Two tasks, registered for **every** module by `LintConventionPlugin` — the one hook every convention
plugin applies. Not opted into per module: an opt-in gate is a convention, and forgetting to opt in
is exactly how the defect arrived.

### `detektAndroidTestSuite` — the coverage half

A detekt task over both `src/androidTest` directories — `kotlin` and `java` — **Kotlin sources
only**, because detekt cannot parse Java (see § 2.1). It runs one rule,
`InstrumentedSuiteSelectorRule`, from `lint-rules/detekt-androidtest-suite.yml`
(`buildUponDefaultConfig = false`, so nothing else is active). Every `@Test` must be reachable by
some selector: it, or its declaring class, must carry `@Smoke` or `@Regression`.

It needs its own task because **the plain `detekt` task cannot see this source set** — its source
resolves to `src/main` + `src/test` only, and probing `:app:app` reports 0 files under
`src/androidTest`. The same reason `:app:app`'s pre-existing `detektAndroidTestNavigation` exists;
this follows that precedent, and the rule is `active: false` in the shared `detekt.yml` because
`src/test` unit tests take no suite annotation.

**It owns its report filenames** — `reports/detekt/detektAndroidTestSuite.xml` and `.txt`. Detekt's
defaults are `detekt.xml`/`detekt.txt`, which the plain `detekt` task in the same module also writes,
and since `detekt` dependsOn this task the plain run overwrites the gate's report every time, leaving
the gate with no durable evidence of its own.

**The import is load-bearing.** The rule runs without type resolution, so it matches by name. A
locally declared `annotation class Smoke` would satisfy a naive name check while leaving the real
filter unsatisfiable — the same false green in a new costume. Coverage is credited only when the
name is bound to `io.github.stslex.workeeper.core.ui.test.annotations` by an import (alias included)
or written fully qualified. Class-level and method-level annotations both count, and both are used
in the repo: `AllExercisesScreenTest` is `@Smoke` at the class with one method also `@Regression`.

**A star import over the annotations package binds every canonical name, and that branch is
load-bearing rather than defensive.** `detekt.yml`'s `WildcardImport` is `active: true` but excludes
`**/test/**`, `**/androidTest/**`, `**/androidHostTest/**`, `**/androidDeviceTest/**`,
`**/commonTest/**`, `**/jvmTest/**`, `**/jsTest/**`, `**/iosTest/**`, and ktlint's `NoWildcardImports`
never reaches androidTest either (the plain `detekt` task cannot see that source set, and
`detekt-androidtest-suite.yml` activates only this rule). Wildcard imports are permitted in precisely
the source set this rule polices, so failing to bind them would report correctly-annotated tests as
unselectable and red the gate on good code. `isAllUnder` is checked **before** the exact-FQN
comparison, because a star import's `importedFqName` is the PACKAGE, not a class, and would otherwise
fall through to "binds nothing".

**Both annotation spellings are read.** `hasAnnotationIn` compares `entry.shortName?.asString()` *and*
the raw `entry.typeReference?.text?.trim()`: `shortName` normalises the identifier — it strips the
backticks off an escaped `` @`Test` `` — while the raw text does not; conversely only the raw text
carries a fully-qualified `@org.junit.Test`. Reading either alone leaves a spelling the Kotlin compiler
accepts and the rule cannot see, which for a test annotation means an unselectable test passing
unreported. Covered by `InstrumentedSuiteSelectorRuleTest`'s `flags an unannotated test written with a
backticked annotation name` and `accepts a backticked suite annotation`.

**Inheritable test classes are refused outright.** `@Smoke` / `@Regression` are not `@Inherited`, and
androidx.test's filter reads the annotations of the CONCRETE class it runs — so a class-level
annotation on an abstract/sealed/open base does not travel to subclasses, and an outer class's
annotation does not propagate to a nested class. The rule therefore rejects any instrumented `@Test`
declared in an inheritable class (`KtTokens.ABSTRACT_KEYWORD` / `SEALED_KEYWORD` / `OPEN_KEYWORD`)
whatever it is annotated with; the other direction is invisible too, because a concrete subclass that
declares no `@Test` of its own is never visited by `visitNamedFunction`. Declare instrumented tests in
the concrete class that runs them.

### `verifyInstrumentedSuiteClasspath` — the resolvability half

Asserts the annotation class files are present on `debugAndroidTestRuntimeClasspath`, resolved
through an artifact view asking for `android-classes-jar`. It is a **classpath** assertion rather
than a dependency-declaration one on purpose: "does `:core:ui:test-utils` appear in the dependency
block" is a proxy that a `compileOnly` declaration, a configuration rename, or moving the
annotations elsewhere would each quietly falsify. What the runner does is look the class up in the
APK's classloader; what this task does is look the class file up on the classpath that APK is built
from.

**Why an artifact view and not the `Configuration`.** A raw `Configuration` added to a file collection
resolves without AGP's `artifactType` attribute, and a dependency publishing several Android variants —
measured on the KMP `:core:core` — is then ambiguous and fails resolution outright. `isLenient = true`
keeps an unrelated resolution problem from masquerading as a verdict: anything it drops is absent from
the scan, which fails this gate rather than passing it.

It hangs off **`assembleDebugAndroidTest`**, which already resolves that configuration — so it adds
resolution work to no build that was not doing it anyway, runs in CI, and precedes every local
`connectedDebugAndroidTest`. Hanging it off `detekt` instead would make every commit resolve every
module's androidTest dependency graph to learn nothing new.

**The assemble hook alone does not in fact precede a local run.** `connectedDebugAndroidTest` does NOT
depend on the `assembleDebugAndroidTest` lifecycle task — it consumes the APK artifacts from their
producers (verified with `--dry-run`) — so hooking the assemble names alone leaves a developer's direct
`./gradlew connectedDebugAndroidTest` running with the gate absent from the task graph; CI is covered
only incidentally, by assembling in an earlier step. The run tasks are therefore hooked in addition:
`connectedDebugAndroidTest` and `connectedAndroidDeviceTest`.

### Why both

`core:ui:mvi` **passed** the classpath check and **failed** the detekt check. `core/ui/kit` and
`feature/app-dialogs/impl` failed both. Neither half subsumes the other — that is measured, not
argued.

### 2.1 The classpath half also rejects Java, because the other half cannot read it

Listing `src/androidTest/java` in the detekt task's source roots buys the **Kotlin** files that live
in that directory — `ExampleInstrumentedTest.kt` is one — and nothing more. `InstrumentedSuiteSelectorRule`
is a detekt rule whose visitor is Kotlin PSI (`visitNamedFunction(KtNamedFunction)`), and detekt's
own source filter admits `.kt`/`.kts` regardless of the directories it is handed. A `.java`
instrumented test is therefore invisible to the coverage half.

Measured with a throwaway unannotated `TempJavaProbeTest.java` under `core/ui/mvi`:
`detektAndroidTestSuite` reported **"2 kotlin files were analyzed", 0 findings**, while
`verifyInstrumentedSuiteClasspath` counted **3 instrumented source files, 0 missing** — the two
halves disagreed on the file count and *both passed*, leaving a test that would run in neither
suite. The repo has zero `.java` instrumented tests today, so the hazard was latent; but
`src/androidTest/java` is a real compiled source root under `convention.composeLibrary`, so such a
file would build and install into the test APK.

`verifyInstrumentedSuiteClasspath` now **fails** on any `.java` file under the instrumented source
roots, naming the reason. The guard lives there rather than on the detekt half because that task's
inputs are its *filtered* source: adding a `.java` file leaves it `UP-TO-DATE`, so a guard attached
to it would never run. The classpath task's `instrumentedSources` is the unfiltered tree, so a new
`.java` file invalidates it — which is exactly why the probe moved its count from 2 to 3.

### 2.2 The gate on a KMP module, and the one part of it phase 7 still owns

Both halves keyed off Android-library names and were therefore **structurally inert on a KMP
module**. Measured on `:core:core`: no `debugAndroidTestRuntimeClasspath`, and no
`assembleDebugAndroidTest`. The gate now:

- scans `src/androidDeviceTest/kotlin` alongside the two `src/androidTest` roots;
- resolves `androidDeviceTestRuntimeClasspath` as well as `debugAndroidTestRuntimeClasspath`;
- hooks `assembleAndroidDeviceTest` — the AGP-KMP device-test APK task, per
  [kmp-phase-2-probes.md](kmp-phase-2-probes.md) → "P4c"; **not** `assembleAndroidTest`, which is
  only the lifecycle aggregate;
- and **hard-fails** when a module has instrumented sources but matches none of the known
  runtime-classpath configurations, instead of scanning an empty collection and passing.

**What this does NOT fix, and phase 7 must.** The same probe records that CI's
`assembleDebugAndroidTest` will not build a KMP deviceTest APK at all, and that the first
instrumented-test module to convert needs an `assembleDebugAndroidTest → assembleAndroidDeviceTest`
alias in the KMP convention. Until that alias exists, a converted module's APK — and with it this
gate — stays outside CI's task graph no matter which task names the gate hooks. The alias is not
written here because no module has device tests yet, so it could not be exercised; it belongs with
the conversion that needs it. The `lintDebug`-onto-`lint` alias already in
`KmpLibraryConventionPlugin` is the precedent for its shape, and it exists for exactly this class of
silent CI vanish.

---

## 3. Evidence

All gates run with `--rerun-tasks --no-build-cache --no-configuration-cache`; detekt invoked
separately from tests.

**Red before green.** On the unfixed tree, `detektAndroidTestSuite` reported 5 findings in
`core/ui/kit`, 10 in `feature/app-dialogs/impl`, 1 in `core/ui/mvi`, and passed `feature/settings` —
the exact per-file counts predicted from the source inventory.
`verifyInstrumentedSuiteClasspath` reported 2 missing of 192 scanned in `core/ui/kit` and 2 of 196
in `feature/app-dialogs/impl`, 0 missing in `core:ui:mvi` and `feature:settings`.

**Mutation, on a module that was never touched by the fix** (`feature:settings`, named, reverted,
never committed):

| mutation | gate | result |
|---|---|---|
| M-1: strip class-level `@Smoke` | `detektAndroidTestSuite` | RED, 2 findings |
| M-2: strip the test-utils edge | `verifyInstrumentedSuiteClasspath` | RED, 2 missing of 210 scanned |

**Coverage, with input counts** (§4's rule: a task over zero inputs is green vacuously).
`verifyInstrumentedSuiteClasspath` runs in all 35 modules; 13 report instrumented sources —
`app:app` 17 files, `core:data:database` 5, `core:ui:mvi` 2, `feature:exercise` 2, nine others 1 —
and 22 report 0 and say so. The 13 match an independent `find` of `src/androidTest` directories.

`:lint-rules:test` — 12 tests for `InstrumentedSuiteSelectorRule`, 0 skipped, 0 failures. Repo-wide
`detekt` green, 55/55 executed. `assembleDebugAndroidTest` green, 1873/1873 executed — which also
proves the new `core:ui:kit` → `core:ui:test-utils` androidTest edge is not a dependency cycle
(`test-utils` depends back on `kit`'s main source set; androidTest is a separate compilation, and
`core:ui:mvi` has carried the identical shape since the app-scope collapse).

### 3.1 The gate caught a bug in itself

On its first run `verifyInstrumentedSuiteClasspath` reported `0 instrumented source files` for
modules that plainly had them, and passed. A `ConfigurableFileCollection` built `from` a directory
yields the directory, not its contents, so the task's own `isFile` filter discarded everything — a
gate that was green because it inspected nothing, which is the precise failure class it was written
to catch. It was caught only because the task prints its input count. That is why the line is a
`fileTree` today, and why §4's "report the input file count" rule should apply to the gate as much
as to the thing gated.

---

## 4. Result: the pin moved from 79 to 64

Full `@Regression` suite on `nav_regression_api34` (API 34, arm64), post-fix:
**BUILD SUCCESSFUL in 12m 12s, 1908 actionable tasks: 1908 executed. 64 tests, 0 failures**, across
13 reporting modules (app:app 35, core:data:database 28, all-exercises 1, ten modules 0).

**The pinned failure list is unchanged** — the triage rule pins *zero expected failures*, and it is
still zero. What changed is the count the suite is described by. Quote **64** against this baseline,
not 79.

Every prior claim resting on 79 was measuring 64 annotated tests plus 15 that androidx.test swept in
because it could not load the annotation class. The phase-3 spec that recorded 79 had already named
the bypass and given the 35/28/1 composition separately, so its conclusion (all passed) is
unaffected and its arithmetic is what made this re-measurement checkable; it now carries a
supersession note. A module selecting 0 tests does not fail the run — measured, `Starting 0 tests`
passes — so removing 15 over-included tests from the regression suite could not and did not red it.
