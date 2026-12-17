# Release Flow

> **Implementation guide.** Current requirements live in [release-branches](../openspec/specs/release-branches/spec.md), [production-delivery](../openspec/specs/production-delivery/spec.md). See the [contract index](../openspec/coverage.md) for related behavior.

This document is the single source of truth for how versions get cut, validated, and shipped to Google Play. It describes the branch model, the version format, every workflow involved, and the recovery procedures for the cases where things go wrong mid-release.

The flow is designed for a single-developer project where reliability and recoverability matter more than parallel-release throughput. It removes the "CI pushes back into a live branch" race condition that previously broke production releases, and decouples the irreversible step (Play upload) from the reversible ones (commits, branches, PRs).

---

## 1. Goals & non-goals

**Goals**
- Eliminate any race between the deploy pipeline and human pushes to `dev`.
- Make every irreversible step (Play upload, tag creation) the *last* thing that happens in its phase, so failures never leave the system in a desynchronized state.
- Bump versions exactly once per release, in a place where two writers cannot collide.
- Allow recovery (retry, partial re-run, skip flaky UI tests) without re-bumping versions or re-uploading to Play.
- Keep `master` as a literal reflection of "what is currently in production".

**Non-goals (explicitly out of scope)**
- Beta channel restructuring. The existing `android_deploy_beta.yml` is not in scope here. A TODO and GitHub Issue track this for later.
- Multi-track or staged rollouts (internal/closed/open testing tracks) for the phone. The one exception is the Wear bundle, which every release ships to the Wear OS internal testing track (§6.1 step 3.10). Wear production, closed testing and listing text are out of scope ([wear-release-pipeline.md](feature-specs/wear-release-pipeline.md) §12).
- Hotfixes from arbitrary historical tags. Hotfixes always cut from current `master`.

---

## 2. Glossary

| Term | Meaning |
|---|---|
| `dev` | Working branch. All feature work merges here. CI never pushes to it. |
| `master` | Production-state branch. Reflects exactly what is in Google Play right now. Only updated by merging release branches in. |
| Release branch | A branch in the `release/` namespace, named `release/release-v.X.Y.Z`. Each release lives on its own branch from cut to merge. |
| Release | A new minor (Y) version. Cut from `dev`. `Z` is always `0`. |
| Hotfix | A patch (Z) version on top of an already-released minor. Cut from `master`. `Z >= 1`. |
| Tag | An annotated git tag named `release-v.X.Y.Z`, created on the release branch *after* a successful Play upload. The presence of a tag means: "this version is live in Play". |
| Cut | The act of creating a release branch from a source branch and bumping the version. |
| Pipeline | The orchestrator workflow that runs build, UI tests, and deploy in sequence on a release branch. |

---

## 3. Branch model

```
              cut release             merge after deploy
   dev ─────────────────────► release/release-v.X.Y.0 ─────────► master
    ▲                                                               │
    │                                                               │
    └──── sync PR ◄─────────────────────────────────────────────────┘
                              push triggers sync


              cut hotfix              merge after deploy
   master ──────────────────► release/release-v.X.Y.Z ─────────► master
                              (Z >= 1)                             │
                                                                   │
   dev ◄──────── sync PR ◄──────────────────────────────────────────┘
```

**Branch protection — `master`:**
- Only mergeable via PR.
- Required PR source: branches matching `release/release-v.*` (enforced by `pr_guard.yml`).
- Required status checks: `Build and Unit Tests`, `KMP iOS kit smoke`, `Release bundle identity`, `pr_guard`.
- Linear history: not required (we merge with merge commits).
- `github-actions[bot]` needs bypass to merge release PRs (Settings → Branches → bypass list). Without this, `gh pr merge` from CI fails on protected master.

**Branch protection — `dev`:**
- No protection beyond standard. Sync PRs are auto-merged when conflict-free.
- `dev` never receives direct pushes from CI.

**Branch lifecycle:**
- A release branch is created by `cut_release.yml`, lives until merged into master, and is deleted as part of the merge step.
- If a release is abandoned, the branch must be deleted manually. The version bump committed to it never leaves the branch (since the PR is never merged).

---

## 4. Versioning

### 4.1 TOML format

In `gradle/libs.versions.toml`:

```toml
[versions]
versionName = "X.Y.Z"   # string, three numeric components separated by dots
versionCode = "N"        # string containing a positive integer; AGP parses to int
```

`versionName` is a string with exactly three numeric components. No `v` prefix. Examples: `"1.5.0"`, `"2.0.0"`, `"1.5.3"`.

`versionCode` is a positive monotonic integer below `1_000_000`. Play accepts a versionCode only once across all form factors of the app: the phone uses the TOML value, strictly larger at every release, and the Wear bundle uses its own range derived from it (§4.5).

### 4.2 Bump rules

| Cut type | Source | `versionName` change | `versionCode` change |
|---|---|---|---|
| Release | `dev` | `X.Y.Z → X.(Y+1).0` | `+1` |
| Hotfix | `master` | `X.Y.Z → X.Y.(Z+1)` | `+1` |

`X` (major) is never bumped automatically. A major bump is a manual edit in dev before cutting a release.

### 4.3 Where bumps happen

**Once per release, at cut time only.** The `cut_release.yml` workflow is the only place that modifies version values. This is the architectural lock that prevents version drift between branches.

`android_deploy_prod.yml` does **not** bump anything. It reads the version from the release branch's TOML (and validates against the branch name), uses the existing values, uploads to Play, and tags.

This means: deploy retries don't bump `versionCode`. If a retry hits Play with a `versionCode` already accepted (rare but possible if `fastlane deploy` partially succeeded and was then re-run), Play will reject with "version code already in use". Recovery is documented in §8.

### 4.4 Branch ↔ version coherence

Two invariants govern the version values on a release branch.

**Invariant 1: branch name == TOML versionName.** The release branch name encodes its version; the TOML on that branch must match. Enforced:
- At cut time: the bump commit is made first, through GitHub's API, and the branch is created at it, so a release branch never exists without its bump. A cut that does not open its PR deletes the branch; only a forced cancel or a lost runner can leave one behind (§8.4).
- At deploy time: the guard step parses the version from `${{ github.ref }}` and compares it to the TOML. Mismatch = fail before upload.

This eliminates the class of bugs where someone hand-edits TOML on a release branch and the branch name lies about what's being released.

**Invariant 2: release versionCode > master versionCode.** Every accepted Play upload requires a strictly larger `versionCode` than any previously uploaded one. Enforced at deploy time: the guard step fetches master's `gradle/libs.versions.toml` and fails if the release branch's `versionCode` is not greater. The error message tells the developer to rebase on master and re-run `bump_version.sh`.

This catches the concurrent-release-and-hotfix collision (see §6.4) before fastlane, where the failure would otherwise occur after a successful build and UI test pass.

### 4.5 Wear identity

The Wear app is the same application as the phone app: same `applicationId`, same signing (a Data Layer requirement). Its version is therefore derived from the same TOML, never bumped on its own ([wear-release-pipeline.md](feature-specs/wear-release-pipeline.md) §5):

| Bundle | versionCode | versionName |
|---|---|---|
| Phone, `:app:store` | TOML `versionCode` | TOML `versionName` |
| Wear, `:app:wear` store flavor | `1_000_000` + TOML `versionCode` | TOML `versionName` + `-wear` |
| Wear, dev flavor | as the store flavor | `X.Y.Z-wear-dev` (the flavor's `-dev` suffix) |

Example: release 1.52.0 with code 53 gives phone `1.52.0 (53)` and watch `1.52.0-wear (1000053)`.

- `ConfigureWearApplication.kt` fails configuration, naming the spec, when the TOML `versionCode` is `>= 1_000_000`: the two ranges would otherwise overlap.
- The offset is constant, so the Wear codes rise exactly when the phone's do, and invariant 2 of §4.4 covers both. `cut_release.yml` stays the only place that bumps.
- Irreversible from the first Wear upload: that code becomes the floor of the Wear range, and a smaller offset could never be uploaded after it.
- The versionName suffix is what separates the watch in Analytics (App version) and, with the versionCode, in Crashlytics.
- The [bundle identity gate](ci-cd.md#bundle-identity-gate) asserts both identities on the real AABs before any Play upload.

---

## 5. Workflow inventory

| Workflow | Trigger | Role |
|---|---|---|
| `android_build_unified.yml` | push:master,dev, pull_request, dispatch, **workflow_call** | Parallel Linux build + unit tests + detekt + lint + single macOS KMP iOS kit smoke. Reusable. |
| `ui_tests.yml` | schedule, dispatch, **workflow_call** | Android smoke and regression tests, plus a manual `test_suite=ios` bridge. |
| `ios_ui_tests.yml` | dispatch, **workflow_call** | Release and manual iOS installed-app UI tests, 5 replacement/crash scenarios, 21 device links and sync proof. |
| `cut_release.yml` | dispatch (mode: release \| hotfix) | Creates release branch, bumps version, opens PR to master. |
| `android_deploy_prod.yml` | dispatch (must be on release/* branch) | Build + UI tests + Play upload + tag + merge PR, then the Wear delivery. Orchestrates the others. |
| `android_deploy_wear.yml` | **workflow_call** from `android_deploy_prod.yml`; dispatch on a `release-v.X.Y.Z` tag | Wear bundle of the same release to the Wear OS internal testing track. Dispatch is the recovery path and works only once the file is on `master`. |
| `sync_master_to_dev.yml` | push:master | Opens PR `master → dev` to propagate version bumps and hotfix changes. |
| `pr_guard.yml` | pull_request:master | Required check; fails if PR source is not a release branch. |
| `github_release_apk.yml` | push:tags `release-*`, dispatch | Builds signed APK and creates GitHub Release. Auto-triggered by tag push from deploy_prod. |
| `android_deploy_beta.yml` | dispatch | Disabled until restructured (Issue #102); race-order fix staged internally so re-enabling as model A needs no further edit. |
| `version_updater.yml` | — | **Removed.** Logic absorbed into `cut_release.yml`. |
| `claude.yml`, `claude-code-review.yml` | various | Unrelated to release flow. Not modified. |

---

## 6. Lifecycles

### 6.1 Standard release

Triggered when there are merged features in `dev` ready to ship.

1. **Cut.** Developer manually triggers `cut_release.yml` with input `mode: release`, dispatched from `dev` (see the dispatch rule below). The workflow ([release-signing.md](feature-specs/release-signing.md) §4.1):
   1. Checks out `dev` at HEAD, and the release helpers of the dispatch ref into `.ci`.
   2. Reads current `versionName` from TOML (e.g., `1.5.0`).
   3. Computes new version: bumps `Y`, sets `Z = 0`, bumps `versionCode +1` (e.g., `1.5.0 → 1.6.0`, code `42 → 43`).
   4. Makes the bump commit `chore: bump to v.1.6.0 (code 43)` through GitHub's REST Git database API with the workflow token: a blob, a tree and a commit whose only parent is `dev` HEAD, with no author, committer or signature, so GitHub signs it as `github-actions[bot]`. The blob and the tree must equal the ones computed locally.
   5. Creates branch `release/release-v.1.6.0` at that commit with `PUSH_TOKEN`, so the branch is born with its bump. GitHub refuses a branch that already exists. The workflow token could not create it, for two reasons ([release-signing.md](feature-specs/release-signing.md) F15, F16): creating a ref at a commit whose `.github/workflows` differ from `master` may need the `workflow` scope, which the workflow token can never hold, and, unless the `all` ruleset sets `do_not_enforce_on_create`, only its bypass actors, the owner among them, may create a branch at a commit that has not passed its checks.
   6. Proves the commit with `release_bump_guard.py`: verified, `dev` HEAD as its only parent, `gradle/libs.versions.toml` as its only file. It reads the commit again while GitHub has not checked the signature yet. A commit that does not pass stops the cut (§8.13).
   7. Opens a PR `release/release-v.1.6.0 → master` titled `Release v.1.6.0`.

   A cut that does not open its PR (a failure, a cancel, a timeout) deletes the branch it created, and only that one. With `dry_run: true` the cut runs steps 1–6 on a throwaway branch `ci/bump-dry-run-<run id>`, deletes it and opens no PR; the run's artifact `bump-commit-attempt-<n>` holds the commit it proved.

   **Dispatch rule.** `master` keeps the old cut, which commits the bump unsigned, until a release-mode cut made after the signed bump landed on `dev` has merged into `master`; a hotfix does not carry it there. Until then, dispatch every cut from `dev`: `gh workflow run cut_release.yml --ref dev -f mode=release` (or `-f mode=hotfix`), or set "Use workflow from" to `dev` in the Actions UI, which defaults to `master`. The mode picks the source branch, so a hotfix is still cut from `master`; the ref supplies the workflow and its helpers. A cut dispatched from `master` makes an unsigned bump. In release mode the branch carries the deploy checks, which stop the deploy before the upload (§8.11): close the PR, delete the branch, and cut again from `dev`. In hotfix mode the branch has no checks, so the upload succeeds and the merge is refused (§8.12).

   The deploy checks come from the release branch itself, which is dispatched with its own `android_deploy_prod.yml`. A hotfix branch is cut from `master`, so until that release-mode cut reaches `master`, **no hotfix branch has the release PR check**, even one cut from a `dev` dispatch with a verified bump. Before dispatching its deploy, list its unverified commits with the command of §8.11; any commit pushed to it (§6.2 step 2) must be signed.

2. **Validation on the PR.** Standard PR triggers fire:
   - `android_build_unified.yml` runs build, unit tests, Detekt, lint, release bundle identity
     and full `KMP iOS kit smoke` verification for the PR into `master` (§7.1).
   - `pr_guard.yml` validates the source branch pattern.
   - These are required checks; the PR can't merge until they pass.

3. **Pipeline.** Developer manually triggers `android_deploy_prod.yml` from the release branch. The workflow:
   1. Guard:
      - Verifies `github.ref` matches `^refs/heads/release/release-v\.\d+\.\d+\.\d+$`. Fails fast otherwise.
      - **Pins the dispatch commit.** Checks out `github.sha` and requires a nonempty value
        matching `git rev-parse HEAD` before exporting `needs.guard.outputs.sha`. The unified
        build, both UI workflows, phone checkout and Wear delivery use this pin. The branch
        name in `github.ref` identifies the release for validation, concurrency and PR lookup.
      - **Branch ↔ TOML coherence**: parses version from branch name, reads TOML, fails if they don't match (§4.4 invariant 1).
      - **versionCode ↔ master coherence**: fetches master's `gradle/libs.versions.toml` and fails if the release branch's `versionCode` is not strictly greater (§4.4 invariant 2). Catches concurrent-release-and-hotfix collisions before fastlane (see §6.4); recovery in §8.6.
      - **PR lookup**: finds the open release PR, exposes its number as `needs.guard.outputs.pr_number`.
      - **Release PR check**: `release_pr_guard.py` reads the PR with `PUSH_TOKEN` and fails unless it can merge at the pinned SHA: `mergeable` is `MERGEABLE`, `mergeStateStatus` is `CLEAN`, `HAS_HOOKS` or `UNSTABLE`, and its head is the pinned SHA. While GitHub has not computed it (`UNKNOWN`), the step reads the PR again, up to 6 times, 10 s apart. The deploy job runs the same check again right before the upload (step 5), which catches a push to the release branch, or a rule change, during the build and UI tests. A failure stops the release with nothing uploaded (§8.11).
   2. Calls `android_build_unified.yml` in full mode on the pinned SHA unless `skip_buid_checks` is true.
   3. Calls `ui_tests.yml` with `test_suite: smoke` and `ios_ui_tests.yml` on that SHA unless `skip_ui_tests` is true. Both must pass even on a build-only skip (§7.3).
   4. Stops at the `production` GitHub Environment for manual approval (required reviewer = developer).
   5. After approval, generates the Play changelog from the previous release tag to the pinned SHA and rechecks the release PR against the pin.
   6. Builds and signs the phone release bundle, asserts its identity with the [bundle identity gate](ci-cd.md#bundle-identity-gate), checks the store listing for Play Console edits (§8.10), and uploads that exact AAB to Play via fastlane.
   7. Creates annotated tag `release-v.1.6.0` on the pinned SHA.
   8. Pushes the tag.
   9. Merges the PR `release/release-v.1.6.0 → master` via `gh pr merge --merge --delete-branch --match-head-commit <pinned-sha>`. `--match-head-commit` aborts the merge if the PR head moved since guard ran — those untested commits would otherwise reach master through the merge.
   10. The `deploy_wear` job calls `android_deploy_wear.yml` on the same pinned SHA ([wear-release-pipeline.md](feature-specs/wear-release-pipeline.md) §7). It verifies that the TOML at that SHA is the version the phone shipped, builds `:app:wear:bundleStoreRelease` with the Crashlytics mapping upload, runs the bundle identity gate with role wear, reads the Play tracks in a read-only edit that is always deleted, and then fails (a track id that is not a non-public Wear track, a configured track that does not exist, or no tracks), skips (the Wear versionCode is already on the track) or, after checking the Wear screenshots for Play Console edits (§8.10), uploads the bundle and the Wear screenshots to `wear:internal` in an edit of its own. The approval of step 4 is the go for this upload too; there is no second approval.

   The order matters: tag and merge happen *after* Play accepts. If Play fails, no tag, no merge — the system stays in a clean retryable state. The Wear job runs after the merge, so its failure never undoes or blocks the phone release (§8.7).

4. **Side effects of tag push.** `github_release_apk.yml` auto-triggers on the new `release-*` tag and builds + publishes a signed APK to GitHub Releases.

5. **Side effects of master push.** `sync_master_to_dev.yml` auto-triggers and opens (or updates) PR `chore/sync-master-to-dev → dev`. If the PR has no conflicts, auto-merge picks it up. If conflicts, developer resolves manually.

### 6.2 Hotfix

Triggered when a bug is found in the currently-released version and dev contains unrelated unreleased changes.

1. **Cut.** Developer triggers `cut_release.yml` with `mode: hotfix`, dispatched from `dev` under the dispatch rule of §6.1 step 1; the source is still `master`. The workflow:
   1. Checks out `master` at HEAD (master always reflects the live production version), and the release helpers of the dispatch ref into `.ci`.
   2. Reads current `versionName` (e.g., `1.6.0`).
   3. Computes new version: bumps `Z`, leaves `Y` (e.g., `1.6.0 → 1.6.1`), bumps `versionCode +1`.
   4. Makes the bump commit on `master` HEAD through the API, creates branch `release/release-v.1.6.1` at it, and proves the commit, as §6.1 step 1 does.
   5. Opens the PR. The dry run and the deletion of a branch that got no PR are the same as in §6.1.

2. **Fix.** Developer pushes the actual bugfix commits directly to `release/release-v.1.6.1`. This is fine — the branch is owned by this hotfix and nobody else writes to it. Every one of them must be signed: `master` requires verified signatures, so an unsigned commit blocks the merge (§8.11, §8.12).

3. **Pipeline & merge.** Same as 6.1 steps 2–5. Until a release-mode cut carries the release PR check into `master`, a hotfix branch runs without it (§6.1 step 1, dispatch rule).

### 6.3 Master → dev sync

Triggered by every push to `master` (i.e., after every release/hotfix merge).

1. `sync_master_to_dev.yml` runs.
2. It calls `peter-evans/create-pull-request` to open or update PR `chore/sync-master-to-dev → dev`. This action is idempotent: if a PR already exists, it updates the branch.
3. Auto-merge is enabled on the PR; it merges itself when checks pass and there are no conflicts.

The expected delta is the version bump in TOML, plus (for hotfixes) the bugfix commits. Conflicts are unusual but possible if dev independently modified `gradle/libs.versions.toml`. Developer resolves manually.

### 6.4 Concurrent release + hotfix

Possible scenario: a release PR (`release/release-v.1.6.0 → master`) is open and going through validation when a critical bug in `1.5.0` is found.

- Hotfix can be cut from `master`. Master is still at `1.5.0` (release PR hasn't merged), so hotfix becomes `1.5.1`.
- Now there are two open PRs to master with conflicting `versionName` and `versionCode` values in TOML.
- Whichever merges first wins. The other PR's deploy fails fast at the guard step (§4.4 invariant 2 — release `versionCode` is no longer strictly greater than master's) the next time it is triggered, with a clear "rebase the release branch and re-run `bump_version.sh`" message. This catches the collision **before** fastlane uploads anything to Play. Recovery procedure in §8.6.
- The branch may also need re-bumping (e.g., if hotfix `1.5.1` merges first, the release PR for `1.6.0` is still valid since `1.6.0 > 1.5.1`; but if release `1.6.0` merges first, hotfix becomes obsolete because the bug should be fixed in `1.6.0` directly or as `1.6.1`). Resolution is a human judgment call.

---

## 7. Pipeline composition

### 7.1 Reusable workflows

`android_build_unified.yml` accepts a required ref for reusable calls.

```yaml
on:
  push:
    branches: [master, dev]
  pull_request:
  workflow_dispatch:
  workflow_call:
    inputs:
      ref:
        type: string
        required: true
        description: "Git ref to check out and build"
```

Only a direct `pull_request` with a PR payload targeting `dev` and no caller ref gets
compile-only iOS checks. The required macOS job builds the Kotlin test sources, device
targets, production framework, app and both Xcode test targets without creating or booting
a simulator. Pushes to `dev` or `master`, PRs into `master` or other targets, manual unified
runs, reusable calls and ambiguous contexts use [full verification](ci-cd.md#kmp-ios-kit-smoke-job).
This includes all 21 simulator suites and the two-process installation epoch proof.
A reusable call inherits the caller's event and always uses full mode, including when
the caller was triggered by a PR.

Both UI workflows require a `ref` for reusable calls. Production passes the guard SHA to
each one and selects `test_suite: smoke` for Android. The weekly Android schedule and the
manual `ui_tests.yml` bridge with `test_suite: ios` run independently of production.

### 7.2 `android_deploy_prod.yml` composition

The following excerpt shows the dependencies and conditions in
[`android_deploy_prod.yml`](../.github/workflows/android_deploy_prod.yml).

```yaml
on:
  workflow_dispatch:
    inputs:
      skip_ui_tests:
        type: boolean
        default: false
        description: "Skip both Android and iOS UI tests on retry only if both passed for this SHA. Build checks are independent."
      skip_buid_checks:   # sic: the input's real name
        type: boolean
        default: false
        description: "Skip build checks on retry only if they passed for this SHA. Both UI suites still run unless skipped separately."
      allow_listing_overwrite:
        type: boolean
        default: false   # never the default; see wear-release-pipeline.md §8

concurrency:
  group: deploy-prod-${{ github.ref }}
  cancel-in-progress: false

jobs:
  guard:
    # - validates branch ↔ TOML coherence + versionCode > master (§4.4)
    # - checks out github.sha and verifies HEAD before exporting outputs.sha (§6.1 step 3)
    # - locates the open release PR and exposes outputs.pr_number

  build:
    needs: guard
    if: ${{ !cancelled() && needs.guard.result == 'success' && needs.guard.outputs.sha != '' && !inputs.skip_buid_checks }}
    uses: ./.github/workflows/android_build_unified.yml
    with:
      ref: ${{ needs.guard.outputs.sha }}
    secrets: inherit

  ui_tests:
    needs: [guard, build]
    if: >-
      ${{ !cancelled() && needs.guard.result == 'success' && needs.guard.outputs.sha != '' &&
          needs.build.result == (inputs.skip_buid_checks && 'skipped' || 'success') &&
          !inputs.skip_ui_tests }}
    uses: ./.github/workflows/ui_tests.yml
    with:
      test_suite: smoke
      ref: ${{ needs.guard.outputs.sha }}
    secrets: inherit

  ios_ui_tests:
    needs: [ guard, build ]
    if: >-
      ${{ !cancelled() && needs.guard.result == 'success' && needs.guard.outputs.sha != '' &&
          needs.build.result == (inputs.skip_buid_checks && 'skipped' || 'success') &&
          !inputs.skip_ui_tests }}
    permissions:
      contents: read
    uses: ./.github/workflows/ios_ui_tests.yml
    with:
      ref: ${{ needs.guard.outputs.sha }}

  deploy:
    needs: [guard, build, ui_tests, ios_ui_tests]
    if: >-
      ${{ !cancelled() && needs.guard.result == 'success' && needs.guard.outputs.sha != '' &&
          needs.build.result == (inputs.skip_buid_checks && 'skipped' || 'success') &&
          needs.ui_tests.result == (inputs.skip_ui_tests && 'skipped' || 'success') &&
          needs.ios_ui_tests.result == (inputs.skip_ui_tests && 'skipped' || 'success') }}
    environment: production    # required reviewer gate
    steps:
      - uses: actions/checkout@v4
        with:
          ref: ${{ needs.guard.outputs.sha }}
          fetch-depth: 0
          token: ${{ secrets.PUSH_TOKEN }}
      # ... release PR recheck, phone upload, tag and merge at the pinned SHA

  deploy_wear:
    needs: [guard, deploy]
    if: ${{ !cancelled() && needs.guard.result == 'success' && needs.guard.outputs.sha != '' && needs.deploy.result == 'success' }}
    uses: ./.github/workflows/android_deploy_wear.yml
    with:
      ref: ${{ needs.guard.outputs.sha }}
      version_name: ${{ needs.guard.outputs.version_name }}
      version_code: ${{ needs.guard.outputs.version_code }}
      allow_listing_overwrite: ${{ inputs.allow_listing_overwrite }}
    secrets: inherit
```

`android_deploy_wear.yml` has two jobs. `resolve` checks the pinned SHA (a call) or the tag (a dispatch) against the TOML at that commit. `deploy` holds `concurrency: deploy-wear-release-v.<version>` with `cancel-in-progress: false`, so a call and a recovery dispatch of the same version never run at once. It has no `environment:`: every secret it reads is repository-scoped, and it asserts each provisioned file is non-empty, because a secret a job cannot see arrives as an empty string.

### 7.3 Skip semantics

Both boolean inputs default to false. Use a skip only on a retry after the corresponding
checks passed for the same SHA. The spelling `skip_buid_checks` is part of the dispatch API.
With a successful guard, a nonempty pinned SHA and no cancellation, exactly these four
combinations allow the phone job to proceed to the `production` environment gate.

| `skip_buid_checks` | `skip_ui_tests` | `build` | `ui_tests` | `ios_ui_tests` |
|---|---|---|---|---|
| false | false | success | success | success |
| true | false | skipped | success | success |
| false | true | success | skipped | skipped |
| true | true | skipped | skipped | skipped |

Both UI jobs keep `needs: [guard, build]`. The explicit `!cancelled()` status check
overrides the implicit `success()` that would otherwise skip both jobs after a requested
build skip. With `true/false`, **both UI jobs must run and pass**. Only `skip_ui_tests`
requests their joint skip. Every dependency result must match the corresponding flag.
Unexpected skips, a one-sided UI skip, failures, cancellations and an absent guard SHA
block deployment. A blocked phone job also blocks Wear. The pre-upload PR recheck still
applies to every eligible retry.

Run 38878876601 (2026-10-16) illustrates why the guard is checked independently. The guard
rejected a `BLOCKED` release PR (§8.11), leaving its dependents skipped. The deployment
condition at the time accepted those skips. Only the pre-upload PR recheck stopped the upload.

Run `python3 -m unittest discover -s .github/scripts -p 'test_deploy_retry.py' -v` to
check the workflow offline. It tests job scheduling and all 256 flag/result combinations.
Exactly four must qualify under valid guard conditions and zero with an invalid guard,
missing SHA or cancellation. No deployment or production credentials are needed.

### 7.4 Concurrency

`concurrency.group: deploy-prod-${{ github.ref }}` ensures only one deploy can run per release branch at a time. Two simultaneous deploys of the same release would race on tag creation and PR merge.

`cancel-in-progress: false` — never auto-cancel a deploy that's running. If a second is queued, it waits.

---

## 8. Recovery procedures

### 8.1 Pipeline failed before Play upload

Examples: detekt found an issue, build failed, smoke test failed, environment approval timed out.

**Recovery:** fix and re-run.
- For code issues: push the fix to the release branch, manually re-trigger `android_deploy_prod.yml` with default inputs.
- For environment timeout: just re-trigger.
- The version is already committed; no bump needed.

### 8.2 Pipeline failed after Play upload but before tag/merge

Examples: tag push got rate-limited, `gh pr merge` hit a transient API error.

**State:** Play has the new version. The release branch has the bumped TOML. No tag exists. No merge happened. `master` does not yet reflect the release.

**Recovery:** manual completion of the missed steps.
1. Locally checkout the release branch.
2. Create the tag: `git tag -a release-v.X.Y.Z -m "Release v.X.Y.Z"`.
3. Push the tag: `git push origin release-v.X.Y.Z`.
4. Merge the PR: `gh pr merge <number> --merge --delete-branch`.

Do **not** re-run `android_deploy_prod.yml` in this state — it would attempt to upload to Play again with the same `versionCode`, which Play will reject. (The pipeline does not have a "resume from after Play" mode by design; this state is rare enough that manual recovery is acceptable.)

### 8.3 Play upload partially succeeded then errored

Examples: fastlane uploaded the AAB but errored on metadata sync, network glitch mid-upload.

**Recovery:** developer must determine Play state via Play Console.
- If the new `versionCode` is **listed** in Play (even as draft/uploaded): treat as §8.2.
- If the new `versionCode` is **not listed**: treat as §8.1 — re-run is safe.

### 8.4 Wrong version cut

Example: ran `cut_release.yml` with `mode: release` when intending `hotfix`, or vice versa.

**Recovery:** abandon the branch.
1. Close the PR (don't merge).
2. Delete the release branch locally and on origin.
3. Re-cut with the correct mode.

The TOML in `master`/`dev` is untouched (cut commits to the new branch only). No cleanup needed beyond the branch itself.

### 8.5 Need to skip UI tests

On a new `android_deploy_prod.yml` dispatch, set `skip_ui_tests: true` only after verifying
both suites passed on the pinned SHA. Leave `skip_buid_checks: false` to run the full build.
Conversely, `skip_buid_checks: true` with `skip_ui_tests: false` retries both UI suites.
Record the reason and prior evidence in the release PR. For unchanged inputs after a
transient failure before upload, “Re-run failed jobs” reuses the upstream results.

### 8.6 Deploy guard rejected: release versionCode is not greater than master's

Example: a hotfix was cut and merged from master while a release branch was already open, so master's `versionCode` advanced past (or equals) the release branch's. The guard step fails with a "must be strictly greater than master's" error, before any build/test/upload runs.

**Recovery:**
1. Locally check out the release branch and rebase it on master:
   ```
   git fetch origin master
   git checkout release/release-v.X.Y.Z
   git rebase origin/master
   ```
2. Resolve any conflicts (typically only `gradle/libs.versions.toml`).
3. Re-bump versions on the rebased branch using the **same mode** the branch was originally cut with:
   ```
   bash ./.github/scripts/bump_version.sh --mode=<release|hotfix>
   git commit -am "chore: re-bump after master advanced"
   git push --force-with-lease
   ```
4. Re-trigger `android_deploy_prod.yml`. The guard now passes because the release `versionCode` is strictly greater than master's.

Nothing has been uploaded to Play, no tag exists, no merge happened — the fix is a rebase + re-bump cycle on the release branch only.

If the rebase changes the branch's intended `versionName` (e.g. a hotfix branch `release/release-v.1.6.1` rebased onto a master at `1.6.1` would re-bump to `1.6.2`, mismatching the branch name and tripping invariant 1), abandon the branch per §8.4 and re-cut instead.

### 8.7 Phone live, Wear job failed

Examples: the configured Wear track id is wrong (the job prints every track id Play returned), the service account lacks permission (§8.8), a Wear store listing DRIFT (§8.10), a transient Play or network error. A configured track that Play does not list is not a failure while it exists: the job asks `edits.tracks.get`, and a returned track (decided like a listed one) or `trackEmpty` (an empty track, which the upload fills) lets it proceed. Only `Track not found` fails.

**State:** the phone release is complete: uploaded, tagged, merged. Only the Wear upload is missing.

**Recovery:** fix the cause, then use "Re-run failed jobs" in the same `android_deploy_prod.yml` run. After the release PR has merged, dispatching `android_deploy_wear.yml` with the tag `release-v.X.Y.Z` also works. Both are idempotent: a Wear versionCode already on the track ends in SKIP, with nothing uploaded.

A wrong track id is the exception: a re-run and a tag dispatch both replay the Fastfile of the pinned release commit, so correcting `WEAR_TRACK` on `dev` cannot reach them. Dispatch `android_deploy_wear.yml` on the tag with `wear_track` set to the right id from the printed list; it overrides the constant for that run only, and the decision step still fails unless the id exists on Play. Whatever its source, the id must name a non-public Wear track: it starts with `wear:` and is neither `wear:production` nor `wear:beta`, or the decision fails before looking at Play. Then correct `WEAR_TRACK` in `fastlane/Fastfile` on `dev` for the next release. The dispatch is available here because the Wear job starts only after the release PR has merged, which puts the workflow on `master`.

A re-run rebuilds the Wear bundle, so its Crashlytics mapping is uploaded again for a build that a SKIP then does not ship. That is harmless.

### 8.8 403 on the Wear upload

The Play service account lacks permission to release to testing tracks. The owner grants it in Play Console (Users and permissions → the service account → release to testing tracks), then re-runs the Wear job (§8.7).

### 8.9 Wear upload rejected: version code already used, but not on the configured track

Stop and inspect the App bundle explorer in Play Console to find where `1_000_000 + versionCode` went. **Never bump the TOML to get around it**: the Wear code is derived from the phone's (§4.5), and a bump would desynchronize both. The decision step already warns when the code sits on another listed track.

### 8.10 Deploy stopped on a store listing DRIFT

supply overwrites every listing text and replaces every image type the repository holds, so a Play Console edit to any of them would be reverted silently by the next deploy. Before each upload, the lanes compare Play's listing with the metadata at the deployed commit and at the previous release tag ([wear-release-pipeline.md](feature-specs/wear-release-pipeline.md) §8). An item Play holds that matches neither is a DRIFT, and the lane stops before uploading anything.

**State:** phone: nothing was uploaded, tagged or merged (§8.1 applies). Wear: the phone release is complete (§8.7 applies).

**Recovery:** the run's `listing-drift-phone-attempt-<n>` or `listing-drift-wear-attempt-<n>` artifact (one per run attempt) holds Play's state of the drifted items, laid out like the repository (`fastlane/metadata/...`, `fastlane/metadata-wear/...`), plus `drift.json` with every verdict and `fetched.json` with each downloaded image's sha256. To adopt it, unpack it and run `python3 .github/scripts/listing_drift.py adopt --out <unpacked directory>` from the repository root. That deletes the repository's files of every drifted image item (so an image or screenshot type Play no longer has, or has fewer of, is removed too) and copies Play's files in.

"Re-run failed jobs" replays the run's pinned commit, so an adoption committed afterwards never reaches it.

- **Phone DRIFT** (nothing is live yet):
  - Keep Play's version: adopt, commit to the release branch and to `dev`, then start a **new** `android_deploy_prod.yml` dispatch on the release branch, which pins the new head.
  - Keep the repository's version: start a new dispatch with `allow_listing_overwrite: true`, which turns the DRIFT into a logged warning for that run only.
- **Wear DRIFT** (the phone release is complete and merged; a retry, re-run or tag dispatch, always checks out the release commit):
  - Keep Play's screenshots: adopt them on `dev` so the next release carries them, then dispatch `android_deploy_wear.yml` on the tag with `skip_listing: true`. That run uploads the bundle alone and leaves the Play listing as it is.
  - Keep the repository's: dispatch on the tag with `allow_listing_overwrite: true`.

The first combined run (1.52.0) compares against `release-v.1.51.0`, which has no Wear metadata: Wear screenshots uploaded in the Console during the form-factor setup surface there as a Wear DRIFT, after the phone is live. A difference only in whitespace normalisation on the phone listing can also surface once; adopt Play's text.

### 8.11 Deploy stopped: the release PR cannot merge

The release PR check, in the guard job or right before the upload, found that the PR cannot merge into `master` at the pinned SHA (§6.1 step 3.1). The run prints `mergeable`, `mergeStateStatus` and the head.

**State:** nothing was uploaded, tagged or merged.

**Recovery,** one per cause:
- `BLOCKED` with an unverified commit: `master` requires verified signatures, and every commit the PR brings must be verified. List the unverified commits:
  ```
  gh api repos/stslex/Workeeper/compare/master...<branch> --paginate --jq '.commits[] | select(.commit.verification.verified | not) | .sha'
  ```
  - The cut's bump: close the PR, delete the branch, and cut again from `dev` (§6.1 step 1).
  - A commit pushed to the release branch (§6.2 step 2): replace it on the branch with a signed one, then start a new `android_deploy_prod.yml` dispatch, which pins the new head.
  - A commit from `dev`: the owner decides between two options. (a) A history rewrite of `dev` that re-signs it. (b) Turn off "Require signed commits" in the `master` ruleset before dispatching the deploy, and turn it on again after the merge, then read the rules back with `gh api repos/stslex/Workeeper/rules/branches/master`. In (b), `master` is unprotected for the length of that run.
- `BLOCKED` while the PR's checks are still running: dispatch again when they are green.
- `DIRTY` or `BEHIND`: resolve, as for any PR.
- `DRAFT`: mark the PR ready.
- A moved head, including a push while the run was queued, fails the PR check. The pin
  stays fixed for that run. Start a new dispatch for the new commit (§8.1).
- Still `UNKNOWN` after every read, or the PR could not be read: GitHub has not answered; dispatch again.

### 8.12 Release live, merge refused by the ruleset

The upload succeeded and the tag was pushed, but `master`'s ruleset refused `gh pr merge`. Either the PR check passed a PR that the ruleset then refused (Assumption S1 of [release-signing.md](feature-specs/release-signing.md) did not hold), or the branch had no PR check: a hotfix branch cut before a release-mode cut carried the check into `master`, whatever ref dispatched its cut (§6.1 step 1, dispatch rule).

**State:** the phone release is live and tagged; `master` does not reflect it, and the Wear job did not run.

**Recovery (owner):**
1. Turn off "Require signed commits" in the `master` ruleset.
2. `gh pr merge <n> --merge --delete-branch --match-head-commit <pinned sha>`.
3. Turn the rule on again, and read the rules back with `gh api repos/stslex/Workeeper/rules/branches/master`.
4. Dispatch `android_deploy_wear.yml` on the tag, as §8.7 describes; `deploy_wear` did not run.

### 8.13 Cut failed: the bump commit is not verified

`release_bump_guard.py` did not pass the bump commit by its last read (§6.1 step 1.6). The run log prints the commit's `verified` and `verification.reason`, its parents and its files.

**State:** nothing was opened, and the cut deleted the branch it created; if its last step reports that it could not, delete the branch by hand (§8.4). The unreferenced commit stays in GitHub's object store, which is harmless.

**Recovery:** read `verification.reason` in the run log, and GitHub's status page, before cutting again.

---

## 9. Setup checklist

One-time configuration after the migration code lands.

**Branch protection rules (Settings → Branches):**
- `master`:
  - Require pull request before merging.
  - Require status checks: `Build and Unit Tests`, `KMP iOS kit smoke`, `Release bundle identity`, `pr_guard`.
  - Restrict who can push: include `github-actions[bot]` in bypass list, or use a PAT with bypass rights stored as `PUSH_TOKEN`.
- `dev`: no protection required.

**GitHub Environment (Settings → Environments):**
- Create `production` environment.
- Add required reviewer: yourself.
- No deployment branch restrictions (the workflow's branch guard handles this).

**Secrets (Settings → Secrets):**
- `PUSH_TOKEN` — PAT with `repo` and `workflow` scopes. Used for: pushing branches, pushing tags, opening PRs, merging PRs. Must have bypass rights on `master` branch protection.
- All existing secrets (`KEYSTORE`, `KEYSTORE_PASSPHRASE`, etc.) remain in use.

**Play Console, for the Wear delivery ([wear-release-pipeline.md](feature-specs/wear-release-pipeline.md) §4, §11):**
- The Wear OS form factor: added by the owner on 2026-09-28.
- Wear internal testers: add each tester account to the Wear OS internal testing track in the Console. Email lists are Console-only; the API manages testers only as Google Groups.
- Service account: needs permission to release to testing tracks, or the Wear upload fails with 403 (§8.8).

**Actions permissions (Settings → Actions → General):**
- Workflow permissions: "Read and write permissions".
- Allow GitHub Actions to create and approve pull requests: enabled (needed for `peter-evans/create-pull-request`).

---

## 10. Migration plan

The migration touches: TOML format, version script, three existing workflows (build, ui-tests, prod deploy), three new workflows (cut, sync, guard), and one removed workflow (version_updater).

It is structured to land in stages so that intermediate states are valid and existing workflows keep working until they're explicitly replaced.

### Stage 1 — Foundation (TOML + script)

- Update `gradle/libs.versions.toml`: change `versionName` to current Play production version in `X.Y.Z` format. Set `versionCode` to one above the latest accepted in Play (so the next deploy works).
- Rewrite `.github/scripts/update_versions.sh` (renamed to `bump_version.sh`) to:
  - Take a `--mode=release|hotfix` flag.
  - Parse `versionName` as `X.Y.Z`.
  - Bump per §4.2.
  - Bump `versionCode +1`.
  - Write back to TOML.
- Add a small unit test or smoke check in the script (run with sample TOML, assert output).

### Stage 2 — Make existing workflows callable

- Add `workflow_call` to `android_build_unified.yml` with `ref` input.
- Add `workflow_call` to `ui_tests.yml` with `test_suite` and `ref` inputs.
- Verify both still work for their existing triggers (PR, push, manual).

### Stage 3 — New workflows

- Add `cut_release.yml` (manual dispatch with mode + source-branch logic).
- Add `pr_guard.yml` (PR validator).
- Add `sync_master_to_dev.yml` (push:master → opens PR).

### Stage 4 — Replace `deploy_prod.yml`

- Rewrite `android_deploy_prod.yml`:
  - Branch guard.
  - TOML/branch coherence check.
  - Calls build + ui_tests reusable workflows.
  - Uses `production` environment.
  - Tag-and-merge happen *after* Play accepts.
- Remove the old commit-and-push-bump logic — version is already committed by `cut_release`.

### Stage 5 — Cleanup & beta race fix

- Delete `version_updater.yml`.
- Apply the race-condition fix to `android_deploy_beta.yml` (re-order: commit & push *before* fastlane upload, OR drop the auto-commit entirely and treat beta the same as prod with its own cut). For now, just re-order to stop the bleeding. File a TODO issue for full beta restructure.

### Stage 6 — Branch protection & one-time merge

- Configure branch protection per §9.
- Configure `production` environment per §9.
- Verify `PUSH_TOKEN` scopes per §9.
- Merge all changes through to `dev` and `master` one final time *manually* (this is the last manual master push).
- From this point on, master only receives merges from release branches.

### Stage 7 — Smoke test the new flow

- Cut a no-op release (e.g., bump to next minor with no other changes) end-to-end.
- Verify: branch created, PR opened, build/UI green, environment gate triggers approval prompt, deploy succeeds, tag pushed, GitHub Release auto-created, master updated, sync PR opened, dev gets the bump.
- If anything is off, fix on a branch and re-run before doing the next real release.

---

## 11. Open questions / future work

- **Beta channel restructure.** Track via GitHub Issue. Decision needed: cut-from-release-branch model (B) vs. keep-as-fast-from-dev (A). Today's flow stays as A with the race fixed.
- **Hotfix from arbitrary historical tag.** Currently hotfix cuts from `master` HEAD only. If a future release has been merged but a hotfix on an *older* released version is needed, this flow can't express it. Adding it would require an optional `source_ref` input to `cut_release.yml`. Defer until the case actually arises.
- **Version source for deploy: TOML vs branch name.** Current design parses branch name and validates against TOML (defense in depth). If this proves redundant in practice, simplify to one or the other.
- **Auto-merge of sync PR.** Setting up auto-merge for `chore/sync-master-to-dev` makes the loop fully hands-off in the no-conflict case. Recommend enabling after the first 2–3 releases prove the sync produces clean PRs.
- **Tracking remaining tech debt items as GitHub Issues** rather than holding them in memory or in `documentation/tech-debt.md` only.
