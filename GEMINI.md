# Gemini project context

Project context for Google's Gemini assistant when working in this repository.

Use the [OpenSpec index](openspec/coverage.md) to find current requirements in
[openspec/specs/](openspec/specs/). Read [the change workflow](openspec/README.md)
before proposing behavior changes. [Documentation](documentation/) owns procedures,
rationale, historical decisions and areas awaiting transfer. Report conflicts with
the implementation and tests. Keep planned changes separate from accepted behavior.

Keep OpenSpec tasks in the existing checkout and serialize their edits there.

## Common Gradle commands

```bash
# Build
./gradlew :app:dev:installDebug
./gradlew :app:store:assembleRelease

# Tests
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest

# Static analysis
./gradlew detekt
./gradlew detekt --auto-correct --no-configuration-cache
./gradlew lintDebug

# Pre-commit runs Detekt on staged Kotlin changes and skips Android Lint.
./setup-hooks.sh
```

## Canonical project knowledge

- [documentation/architecture.md](documentation/architecture.md) — modules, MVI, DI, data flow.
- [documentation/features.md](documentation/features.md) — what each feature does.
- [documentation/testing.md](documentation/testing.md) — unit + UI test strategy.
- [documentation/ci-cd.md](documentation/ci-cd.md) — workflows, release pipeline.
- [documentation/lint-rules.md](documentation/lint-rules.md) — Detekt MVI rules + Android Lint.
- [CONTRIBUTING.md](CONTRIBUTING.md) — contributor workflow, commit format.

## Workflow recipes (`.claude/skills/`)

These are Claude Code-shaped skill files. Read them as procedural recipes for common tasks:

- [`add-feature`](.claude/skills/add-feature.md) — scaffold a new `feature/<name>` module.
- [`write-handler-test`](.claude/skills/write-handler-test.md) — JUnit 5 unit test for an MVI
  handler or `*StoreImpl`.
- [`write-ui-test`](.claude/skills/write-ui-test.md) — `@Smoke` Compose UI test with
  `BaseComposeTest`.
- [`add-database-migration`](.claude/skills/add-database-migration.md) — Room schema migration
  + test.
- [`refactor-with-mvi-rules`](.claude/skills/refactor-with-mvi-rules.md) — resolve a custom
  Detekt rule violation.

## Current focus

- `master` is the release branch; ongoing work targets `dev`.
- UI tests (`ui_tests.yml`) are `workflow_dispatch`-only and do not gate PRs.
- `mockup_gate.yml` runs `documentation/mockups/shell_gate.py` on every PR except those into
  `master`, plus its `--target f52462c7` known negative, which must go red. Editing
  `documentation/mockups/pass2d.html` **or** `AppColors.kt` can red it; reproduce with
  `python3 documentation/mockups/shell_gate.py --base "$(git merge-base origin/$PR_BASE HEAD)" -v`,
  where `$PR_BASE` is the branch the PR targets — `dev` for most work, but the branch below
  you in a stack, which is what CI uses and is not the same baseline.
  A `:root` token change must be declared with an `Allow-root-change: <names>` commit trailer —
  the workflow reads the declaration out of the commits in the range, never from a flag.
- The pre-commit hook in `.githooks/pre-commit` runs Detekt for added, copied, modified or renamed Kotlin files and skips Android Lint.
- Privacy policy at `docs/index.md` and `docs/_config.yml` are locked by Play Console; do not
  modify them.
- Conventional Commit rules — including the canonical type list — are documented in
  [.github/git-commit-instructions.md](.github/git-commit-instructions.md).
