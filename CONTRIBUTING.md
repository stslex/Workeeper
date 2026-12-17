# Contributing to Workeeper

Thanks for your interest in contributing. This document covers what you need to know to land a
change: the development setup, the architecture and lint rules a change must respect, the test
expectations, the commit and PR conventions, and the release workflow.

## Before you start

Find the relevant [OpenSpec contracts](openspec/coverage.md) and follow the
[change workflow](openspec/README.md) when behavior changes. Keep implementation
guides and operating procedures in documentation. Run
`node .github/scripts/check_openspec.mjs` from the repository root with OpenSpec 2.4.1.

- Read the [Code of Conduct](CODE_OF_CONDUCT.md). Participation in this project is governed by it.
- Skim [documentation/architecture.md](documentation/architecture.md) so you know the MVI
  contract and module boundaries you'll be working with.
- If you're touching a specific feature, check
  [documentation/features.md](documentation/features.md) for the State / Action / Event surface
  it already exposes.

## Local setup

Tools required:

- Android Studio (latest stable).
- JDK 21 (set both for the IDE and the Gradle JVM).
- Android SDK with Build Tools matching the pinned `compileSdk` in
  `gradle/libs.versions.toml`.
- Ruby 3.3 with Minitest and REXML for workflow tests, Wear acceptance and Fastlane.
- Node.js 22 and OpenSpec 2.4.1 for contract checks.

Per-variant Firebase configs at `app/dev/google-services.json` and
`app/store/google-services.json` and a `keystore.properties` at the repo root are required for
release builds. None of these are committed; obtain them from the project owner if you need to
build a signed artifact. Debug builds of `:app:dev` do not need a real keystore for most
day-to-day work.

A debug install on a connected device:

```bash
./gradlew :app:dev:installDebug
```

## Branches and where to open PRs

- `master` is the long-lived release branch. Pushes to it retrigger the unified build and are
  the source for release tagging.
- `dev` is the integration branch for ongoing work. Open PRs against `dev` unless you are
  cherry-picking a hotfix straight to `master`.

## Required checks before pushing

Run these locally before you push. They are also enforced in CI by
`.github/workflows/android_build_unified.yml`:

```bash
./gradlew detekt
./gradlew lintDebug
./gradlew testDebugUnitTest
```

If you touched `documentation/mockups/pass2d.html` or the colour tokens in `AppColors.kt`, one more
check applies — `.github/workflows/mockup_gate.yml` runs it on your PR:

```bash
# The baseline must be the branch your PR targets, which is what CI uses. That is `dev` for
# most work — but the branch below you if your PR is stacked, and substituting `dev` there
# reports the parent PR's token changes as yours.
PR_BASE=dev
ruby documentation/mockups/shell_gate.rb --base "$(git merge-base "origin/$PR_BASE" HEAD)" -v
```

It needs Ruby with JSON and Open3 and a headless Chromium on `PATH`. A change to a `:root` token must be
declared on the commit that makes it, with an `Allow-root-change: rust, meta` trailer naming exactly
the tokens that changed; the gate fails if the declaration and the diff disagree in either
direction. See [documentation/ci-cd.md](documentation/ci-cd.md#mockup-appearance-gate).

If detekt produces formatting findings, run `./gradlew detekt --auto-correct --no-configuration-cache` to fix them
in place. The [pre-commit hook](documentation/lint-rules.md#pre-commit-hook) runs Detekt
for staged Kotlin additions, copies, modifications and renames. Run Android Lint separately.

UI tests are not required for every PR. Run them locally when you touch Compose code:

```bash
# Smoke tests only (fast)
./gradlew connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.annotation=io.github.stslex.workeeper.core.ui.test.annotations.Smoke \
  --continue
```

See [documentation/testing.md](documentation/testing.md) for the full testing strategy.

## Code style

- Kotlin official style. 4-space indentation, no tabs.
- Naming: UpperCamelCase classes/objects, lowerCamelCase functions and properties,
  UPPER_SNAKE_CASE constants. Packages are lowercase, dot-separated, and respect the
  `core/*` / `feature/*` / `app/*` layout.
- Android resources are snake_case (e.g. `ic_bottom_app_bar_chart_icon_24`,
  `bottom_bar_label_charts`).
- Compose previews live in the same file as the composable they preview, suffixed `Preview`.

The custom Detekt rules in `lint-rules/` enforce most of the MVI-specific naming and
structural rules — see
[documentation/lint-rules.md](documentation/lint-rules.md#custom-detekt-mvi-rules) for the
full list and good/bad examples.

## Architecture rules to respect

When adding to a feature module:

- The Store contract (`State`, `Action`, `Event`) must conform to the MVI Detekt rules:
  immutable data-class State, sealed Action / Event, and the Store interface.
- New handlers belong in `feature/<name>/.../mvi/handler/<Category>Handler.kt`. Use
  constructor injection with `@Inject` and annotate the class
  `@SingleIn(<Feature>Scope::class)` (feature scope, never `AppScope`). This applies to
  `NavigationHandler` too — a `@SingleIn(<Feature>Scope::class) @Inject`-constructed
  handler depending on `Navigator` is the canonical shape after the lifecycle-safe
  navigation refactor.
- Repositories, DataStores, the database, `Storage`, and `StoreDispatchers` are
  `@SingleIn(AppScope::class)`. Handlers, Interactors, and Mappers are
  `@SingleIn(<Feature>Scope::class)`. Stores (`*Store` interfaces and their `*StoreImpl`
  ViewModels) are UNSCOPED — a class-level `@Inject` with no scope annotation, retained
  by the `ViewModelStore` via `rememberMetroStoreProcessor`. A screen that needs route
  arguments takes them as a `@Provides` bound instance on its feature's
  `@GraphExtension.Factory`, not as an `@Assisted` Store parameter (`ScreenInjectionRule`
  keeps the arg confined to the Store's primary constructor).

### Navigation

- New routes are `@Serializable` entries in
  `core/ui/navigation/.../Screen.kt`. Route arguments are value-type fields on the
  `data class` route (`String?`, `Long`, etc.) — never `NavController`,
  `NavBackStackEntry`, `SavedStateHandle`, `Activity`, or `Context`.
- Stores and `NavigationHandler`s depend on `Navigator` (the command-bus interface in
  `core/ui/navigation`). The Metro app graph provides the app-scoped implementation
  `NavigatorEventBus` (`app/common/.../navigation/NavigatorEventBus.kt`), declared
  `@SingleIn(AppScope) @ContributesBinding(AppScope, binding<Navigator>()) @Inject`,
  which stores only a `SharedFlow<NavigationCommand>` and three emit methods. It holds
  no controller.
- The App/UI bridge — `App.kt` + `NavigatorExt.NavigationEventBusSetup` — is the
  ONLY place AndroidX Navigation operations execute. `App.kt` owns
  `rememberNavController()` and feeds it into the bridge through a
  composition-scoped `NavigatorHolder`. The bridge collects commands keyed on the
  current `NavController` via `LaunchedEffect(navController)`, so it rebinds on
  every recomposition / activity recreation.
- `NavHostController`, `NavController`, `NavBackStackEntry`, `SavedStateHandle`,
  `Activity`, and `Context` MUST NOT be retained by any `ViewModel`, `Store`,
  `Handler`, `Interactor`, `Mapper`, or `@SingleIn(AppScope)` binding. The only object
  allowed to live at app scope is the command-only `NavigatorEventBus`.
- Navigation **results** are typed on the destination: it implements
  `ScreenWithResult<R>`, the producer calls
  `navigator.popBackWithResult(Screen.<X>::class, value)`, and the consumer's graph uses
  `navComponentScreenWithResults(<Feature>) { results, processor -> ... }` with
  `results.OnResult(Screen.<X>::class) { … }`. Reading is nullable — `null` means "no
  result". `OnResult` clears after delivering, so there is no reset to remember.
- **A graph forwards a result to the Store; it does not interpret one.** Parsing and
  branching belong in a Handler. `SavedStateHandle` no longer reaches a graph composable
  at all — `NavResults` holds it privately.
- Navigation decisions stay in `Action.Navigation.<X>` consumed by the feature's
  `NavigationHandler`. Never model navigation as `Event.Navigate*`.

The full architectural rationale lives in
[documentation/architecture.md → Navigation](documentation/architecture.md#navigation),
the lifecycle-safe navigation refactor checklist in
[`.claude/skills/refactor-with-mvi-rules.md`](.claude/skills/refactor-with-mvi-rules.md),
and the lint-rule scope expectations in
[documentation/lint-rules.md → MetroScopeRule scope expectations](documentation/lint-rules.md#scope-expectations-for-the-navigation-layer).

### Other surfaces

- Surface user feedback through Events: emit `Event.Snackbar*` or `Event.Haptic*` and
  let the Compose layer translate them into `SnackbarManager.showSnackbar(...)` or
  `LocalHapticFeedback.current.performHapticFeedback(...)` calls.

If the feature does not already expose what you need, model the new behavior into the
existing `Action` and `Event` surface rather than reaching around it.

## Commits

Workeeper uses **Conventional Commits**. The canonical specification — including the type list
GitHub Copilot uses to draft commit messages — lives at
[.github/git-commit-instructions.md](.github/git-commit-instructions.md). Read it once and
follow it.

Quick reference (full rules and examples in the canonical file):

```
<type>(<optional scope>): <short description>

<optional body>
```

Common types: `feat`, `fix`, `perf`, `refactor`, `security`, `deps`, `docs`, `build`, `ci`,
`chore`, `style`, `test`. Multi-prefix subject lines (one type per line) plus a `Summary:`
section in the body are accepted for changes that span concerns.

Examples:

- `feat: add label filtering to all-exercises`
- `fix(charts): handle empty date range`
- `refactor: extract sets-dialog state into a value class`

## Pull requests

- Keep PRs focused. One PR per concern is easier to review than a sweeping change.
- Write a short description that says **what** changed and **why**. Reference the issue if one
  exists.
- Attach screenshots or recordings for UI-visible changes.
- Note any breaking changes (new minimum Android version, schema migration, public-API changes
  in `core/`).
- Confirm `detekt`, `lintDebug`, and `testDebugUnitTest` pass locally. If a UI-affecting change
  needs UI tests, run the smoke suite locally before requesting review.

The unified GitHub Actions workflow runs detekt, Android Lint, the build, and unit tests on
every PR; UI tests are opt-in via `ui_tests.yml`. See
[documentation/ci-cd.md](documentation/ci-cd.md) for full pipeline details.

## Schema and data migrations

Room is set to `exportSchema = true` and writes to
`core/data/database/schemas/io.github.stslex.workeeper.core.data.database.AppDatabase/`. When
you change an entity:

1. Bump `APP_DATABASE_VERSION` in
   `core/data/database/.../migration/MigrationsRegistry.kt`. `AppDatabase` reads that
   constant on `@Database(version = ...)`; do not hardcode a version on the annotation.
2. Add a new `Migration<n+1>` object under `core/data/database/.../migration/` and append it
   to the `MIGRATIONS` array in the same `MigrationsRegistry.kt`. That array is the only
   registration site — `buildAppDatabase(...)` in `AppDatabaseFactory.kt` spreads it onto the
   `Room.databaseBuilder` chain, and there is deliberately no destructive fallback there.
3. Add a `MigrationTestHelper` test in
   `core/data/database/src/androidTest/.../AppDatabaseMigrationTest.kt`.
4. Commit the freshly generated `<version>.json` schema file.

The step-by-step recipe lives in
[`.claude/skills/add-database-migration.md`](.claude/skills/add-database-migration.md).

## Releases

Contributors do not cut releases — the maintainer triggers the deploy workflows manually. For
context, the release pipeline is documented in
[documentation/ci-cd.md](documentation/ci-cd.md#release-pipeline). Tags follow `beta-v<version>`
and `release-v<version>`; the latter triggers the GitHub APK release automatically.

## Reporting issues

- **Bugs:** [`.github/ISSUE_TEMPLATE/bug_report.md`](.github/ISSUE_TEMPLATE/bug_report.md).
- **Feature requests:** [`.github/ISSUE_TEMPLATE/feature_request.md`](.github/ISSUE_TEMPLATE/feature_request.md).

If you need to flag a security concern, please contact the maintainer privately rather than
filing a public issue.
