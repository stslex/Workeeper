# Workeeper contract index

Use the middle column for current requirements and scenarios. Each entry in the right column links
to the original design, its source and test references, and the limits of that evidence. Refer to
[the workflow](README.md) for subsequent changes. The initial import covers the implementation
at [9026bab35](https://github.com/stslex/Workeeper/commit/9026bab35a8112a1ab891c4ff159e573dab9ce58)
and introduces the OpenSpec workflow in this PR.

Shared screen behavior applies to Android and the iOS host unless a platform limit is stated.
Drive and the Wear companion require Android. A reference to a test is evidence of test design.
See [verification notes](../documentation/openspec-baseline.md) for gaps and targeted checks.
Use the [scenario matrix](verification/README.md) to find individual checks and their limits.

## Workouts and application screens

[Scenario evidence for workouts and screens](verification/workouts.md)

| Responsibility | Current contracts | Import evidence |
| --- | --- | --- |
| Workout entry on Android and iOS | [workout-start](specs/workout-start/spec.md), [session-conflicts](specs/session-conflicts/spec.md) | [baseline-workout-start](changes/archive/2026-12-17-baseline-workout-start/design.md) |
| Exercise management | [exercise-library](specs/exercise-library/spec.md), [exercise-editor](specs/exercise-editor/spec.md) | [baseline-exercises](changes/archive/2026-12-17-baseline-exercises/design.md) |
| Exercise and training tags | [tags](specs/tags/spec.md) | [baseline-tags](changes/archive/2026-12-17-baseline-tags/design.md) |
| Exercise images on Android and iOS | [exercise-images](specs/exercise-images/spec.md), [image-viewer](specs/image-viewer/spec.md) | [baseline-exercise-media](changes/archive/2026-12-17-baseline-exercise-media/design.md) |
| Training templates | [training-library](specs/training-library/spec.md), [training-editor](specs/training-editor/spec.md) | [baseline-trainings](changes/archive/2026-12-17-baseline-trainings/design.md) |
| Plan editing and resolution | [plan-editor](specs/plan-editor/spec.md), [exercise-plans](specs/exercise-plans/spec.md) | [baseline-plan-editor](changes/archive/2026-12-17-baseline-plan-editor/design.md) |
| Live workout editing | [live-workout](specs/live-workout/spec.md), [set-tracking](specs/set-tracking/spec.md) | [baseline-live-workout](changes/archive/2026-12-17-baseline-live-workout/design.md) |
| Workout completion | [workout-completion](specs/workout-completion/spec.md), [adhoc-exercises](specs/adhoc-exercises/spec.md) | [baseline-workout-completion](changes/archive/2026-12-17-baseline-workout-completion/design.md) |
| Past sessions | [session-history](specs/session-history/spec.md) | [baseline-history](changes/archive/2026-12-17-baseline-history/design.md) |
| Exercise progress | [personal-records](specs/personal-records/spec.md), [exercise-charts](specs/exercise-charts/spec.md) | [baseline-progress](changes/archive/2026-12-17-baseline-progress/design.md) |
| Home and start card | [home-dashboard](specs/home-dashboard/spec.md), [start-card](specs/start-card/spec.md) | [baseline-home](changes/archive/2026-12-17-baseline-home/design.md) |
| Shared settings | [settings](specs/settings/spec.md) | [baseline-settings](changes/archive/2026-12-17-baseline-settings/design.md) |
| Archiving and deletion | [archive](specs/archive/spec.md), [permanent-deletion](specs/permanent-deletion/spec.md) | [baseline-archive](changes/archive/2026-12-17-baseline-archive/design.md) |
| Shared UI behavior | [navigation](specs/navigation/spec.md), [app-dialogs](specs/app-dialogs/spec.md), [user-feedback](specs/user-feedback/spec.md) | [baseline-shared-ui](changes/archive/2026-12-17-baseline-shared-ui/design.md) |

## Data and runtime

[Scenario evidence for storage and runtime](verification/data.md)

| Responsibility | Current contracts | Import evidence |
| --- | --- | --- |
| Relational workout data | [workout-data](specs/workout-data/spec.md) | [baseline-data-model](changes/archive/2026-12-17-baseline-data-model/design.md) |
| Local storage and migration | [database-migrations](specs/database-migrations/spec.md) | [baseline-database](changes/archive/2026-12-17-baseline-database/design.md) |
| Preference persistence | [preferences](specs/preferences/spec.md) | [baseline-preferences](changes/archive/2026-12-17-baseline-preferences/design.md) |
| Application lifecycle | [application-runtime](specs/application-runtime/spec.md), [database-replacement](specs/database-replacement/spec.md) | [baseline-runtime](changes/archive/2026-12-17-baseline-runtime/design.md) |
| Android Google Drive backup | [drive-auth](specs/drive-auth/spec.md), [drive-backup](specs/drive-backup/spec.md) | [baseline-backup](changes/archive/2026-12-17-baseline-backup/design.md) |
| Android automatic backup | [automatic-backup](specs/automatic-backup/spec.md) | [baseline-auto-backup](changes/archive/2026-12-17-baseline-auto-backup/design.md) |
| Optional Android JSON export | [drive-export](specs/drive-export/spec.md) | [baseline-drive-export](changes/archive/2026-12-17-baseline-drive-export/design.md) |
| Android restore and recovery | [backup-restore](specs/backup-restore/spec.md), [restore-recovery](specs/restore-recovery/spec.md) | [baseline-recovery](changes/archive/2026-12-17-baseline-recovery/design.md) |
| Diagnostics and performance | [telemetry](specs/telemetry/spec.md), [performance-traces](specs/performance-traces/spec.md) | [baseline-telemetry](changes/archive/2026-12-17-baseline-telemetry/design.md) |

## Platform services

[Scenario evidence for platform services](verification/platforms.md)

| Responsibility | Current contracts | Import evidence |
| --- | --- | --- |
| Android launch and platform services | [android-host](specs/android-host/spec.md) | [baseline-android](changes/archive/2026-12-17-baseline-android/design.md) |
| Native iOS hosting | [ios-host](specs/ios-host/spec.md), [ios-installation](specs/ios-installation/spec.md) | [baseline-ios](changes/archive/2026-12-17-baseline-ios/design.md) |
| iOS database replacement | [ios-replacement](specs/ios-replacement/spec.md) | [baseline-ios-replacement](changes/archive/2026-12-17-baseline-ios-replacement/design.md) |
| Wear OS presentation | [wear-controller](specs/wear-controller/spec.md), [wear-surfaces](specs/wear-surfaces/spec.md) | [baseline-wear-ui](changes/archive/2026-12-17-baseline-wear-ui/design.md) |
| Phone and watch interoperability | [wear-protocol](specs/wear-protocol/spec.md), [wear-mutations](specs/wear-mutations/spec.md) | [baseline-wear-protocol](changes/archive/2026-12-17-baseline-wear-protocol/design.md) |
| Wear OS synchronization | [wear-sync](specs/wear-sync/spec.md), [wear-cache](specs/wear-cache/spec.md) | [baseline-wear-sync](changes/archive/2026-12-17-baseline-wear-sync/design.md) |

## Engineering and delivery

[Scenario evidence for engineering and delivery](verification/engineering.md)

| Responsibility | Current contracts | Import evidence |
| --- | --- | --- |
| Module and navigation boundaries | [feature-boundaries](specs/feature-boundaries/spec.md), [navigation-ownership](specs/navigation-ownership/spec.md) | [baseline-architecture](changes/archive/2026-12-17-baseline-architecture/design.md) |
| State and event processing | [mvi-lifecycle](specs/mvi-lifecycle/spec.md), [screen-state](specs/screen-state/spec.md) | [baseline-mvi](changes/archive/2026-12-17-baseline-mvi/design.md) |
| Metro graph lifetime | [dependency-injection](specs/dependency-injection/spec.md) | [baseline-dependency-injection](changes/archive/2026-12-17-baseline-dependency-injection/design.md) |
| Shared Kotlin and Compose libraries | [kmp-targets](specs/kmp-targets/spec.md), [kmp-ownership](specs/kmp-ownership/spec.md) | [baseline-kmp](changes/archive/2026-12-17-baseline-kmp/design.md) |
| Shared visual and interaction rules | [design-system](specs/design-system/spec.md) | [baseline-design-system](changes/archive/2026-12-17-baseline-design-system/design.md) |
| Android and Wear packaging | [android-build](specs/android-build/spec.md) | [baseline-build](changes/archive/2026-12-17-baseline-build/design.md) |
| Static checks and local hooks | [static-analysis](specs/static-analysis/spec.md) | [baseline-static-analysis](changes/archive/2026-12-17-baseline-static-analysis/design.md) |
| Verification evidence | [test-evidence](specs/test-evidence/spec.md), [platform-verification](specs/platform-verification/spec.md) | [baseline-testing](changes/archive/2026-12-17-baseline-testing/design.md) |
| Continuous integration | [pr-verification](specs/pr-verification/spec.md), [ui-verification](specs/ui-verification/spec.md) | [baseline-ci](changes/archive/2026-12-17-baseline-ci/design.md) |
| Release automation | [release-branches](specs/release-branches/spec.md), [production-delivery](specs/production-delivery/spec.md) | [baseline-release](changes/archive/2026-12-17-baseline-release/design.md) |
| Contributor and agent workflow | [change-management](specs/change-management/spec.md), [contributor-workflow](specs/contributor-workflow/spec.md) | [baseline-development-workflow](changes/archive/2026-12-17-baseline-development-workflow/design.md) |

## Entry points

The shared routes below are registered in [AppNavigationHost](../app/common/src/commonMain/kotlin/io/github/stslex/workeeper/host/AppNavigationHost.kt).
Route arguments, restoration and result delivery also use `navigation` and `navigation-ownership`.

| Route | Primary behavior |
| --- | --- |
| Home | `home-dashboard`, `start-card`, `workout-start` |
| AllExercises | `exercise-library`, `tags` |
| AllTrainings | `training-library`, `tags` |
| Training | `training-editor`, `session-conflicts` |
| Exercise | `exercise-editor`, `exercise-images`, `personal-records` |
| LiveWorkout | `live-workout`, `set-tracking`, `adhoc-exercises`, `workout-completion` |
| PastSession | `session-history` |
| ExerciseChart | `exercise-charts` |
| ExerciseImage | `image-viewer` |
| PlanEditor.Existing | `plan-editor`, `exercise-plans` |
| Settings | `settings`, `preferences`, `drive-auth`, `drive-backup`, `automatic-backup`, `drive-export`, `backup-restore` |
| Archive | `archive`, `permanent-deletion` |

Cross-screen notices use `app-dialogs`. Recovery activities and Retry belong to `android-host`
and `ios-host`. Worker scheduling, watch Tile, controller and RPC services can operate outside
the shared navigation host.

## Module ownership

Each [included Gradle project](../settings.gradle.kts) has a primary contract below. The table
maps implementation entry points to the catalog. Contracts may span several modules.

| Module | Contract IDs |
| --- | --- |
| `:app:app` | `android-host`, `application-runtime`, `database-replacement`, `telemetry`, `performance-traces` |
| `:app:common` | `navigation`, `navigation-ownership`, `user-feedback` |
| `:app:ios` | `ios-host`, `ios-installation`, `ios-replacement` |
| `:app:dev` | `android-build` |
| `:app:store` | `android-build` |
| `:app:wear` | `wear-controller`, `wear-surfaces`, `wear-cache`, `wear-sync` |
| `:core:core` | `application-runtime`, `telemetry`, `exercise-images` |
| `:core:ui:kit` | `design-system`, `user-feedback` |
| `:core:ui:design-tokens` | `design-system` |
| `:core:ui:golden-harness` | `platform-verification` |
| `:core:ui:navigation` | `navigation`, `navigation-ownership` |
| `:core:ui:mvi` | `mvi-lifecycle`, `screen-state`, `dependency-injection`, `performance-traces` |
| `:core:ui:test-utils` | `platform-verification` |
| `:core:data:database` | `workout-data`, `database-migrations`, `database-replacement` |
| `:core:data:database-test` | `test-evidence` |
| `:core:data:exercise` | `workout-data`, `session-conflicts`, `personal-records`, `exercise-plans` |
| `:core:data:dataStore` | `preferences`, `restore-recovery` |
| `:core:data:backup:api` | `drive-backup`, `backup-restore`, `restore-recovery` |
| `:core:data:backup:google-drive` | `drive-auth`, `drive-backup`, `drive-export` |
| `:core:data:backup:scheduling` | `automatic-backup` |
| `:core:data:backup:worker` | `automatic-backup`, `drive-export` |
| `:core:wear-protocol` | `wear-protocol`, `wear-mutations` |
| `:core:ui:plan-editor` | `plan-editor` |
| `:core:ui:start-mode` | `start-card` |
| `:feature:exercise` | `exercise-editor`, `exercise-images`, `workout-start` |
| `:feature:exercise-chart` | `exercise-charts` |
| `:feature:all-exercises` | `exercise-library`, `tags` |
| `:feature:all-trainings` | `training-library`, `tags` |
| `:feature:single-training` | `training-editor`, `session-conflicts` |
| `:feature:settings` | `settings`, `drive-auth`, `backup-restore` |
| `:feature:archive` | `archive`, `permanent-deletion` |
| `:feature:home` | `home-dashboard`, `start-card`, `workout-start` |
| `:feature:live-workout` | `live-workout`, `set-tracking`, `workout-completion`, `adhoc-exercises` |
| `:feature:past-session` | `session-history` |
| `:feature:image-viewer` | `image-viewer` |
| `:feature:plan-editor` | `plan-editor`, `exercise-plans` |
| `:feature:app-dialogs:api` | `app-dialogs` |
| `:feature:app-dialogs:impl` | `app-dialogs`, `restore-recovery` |
| `:feature:recovery` | `restore-recovery`, `android-host` |
| `:feature:wear-bridge` | `wear-sync`, `wear-mutations` |
| `:lint-rules` | `static-analysis`, `feature-boundaries` |

The [convention build](../build-logic/convention) owns `kmp-targets`, `kmp-ownership`,
`android-build` and verification tasks. The [standalone Kotlin checks](../lint-rules/project-checks)
verify APK manifests, Wear transport boundaries, tracked files and iOS telemetry for
`android-build`, `static-analysis`, `pr-verification` and `telemetry`.
The [native app](../iosApp) owns iOS scene and
media integration. [Fastlane](../fastlane/Fastfile) participates in `production-delivery`.

## Workflow ownership

| GitHub Actions workflow | Contract IDs |
| --- | --- |
| [android_build_unified](../.github/workflows/android_build_unified.yml) | `pr-verification`, `test-evidence`, `platform-verification` |
| [mockup_gate](../.github/workflows/mockup_gate.yml) | `pr-verification` |
| [ui_tests](../.github/workflows/ui_tests.yml) | `ui-verification` |
| [ios_ui_tests](../.github/workflows/ios_ui_tests.yml) | `ui-verification`, `platform-verification` |
| [cut_release](../.github/workflows/cut_release.yml) | `release-branches` |
| [pr_guard](../.github/workflows/pr_guard.yml) | `release-branches` |
| [sync_master_to_dev](../.github/workflows/sync_master_to_dev.yml) | `release-branches` |
| [android_deploy_beta](../.github/workflows/android_deploy_beta.yml) | `production-delivery` |
| [android_deploy_prod](../.github/workflows/android_deploy_prod.yml) | `production-delivery` |
| [android_deploy_wear](../.github/workflows/android_deploy_wear.yml) | `production-delivery` |
| [github_release_apk](../.github/workflows/github_release_apk.yml) | `production-delivery` |
| [claude](../.github/workflows/claude.yml) | `contributor-workflow` |
| [claude-code-review](../.github/workflows/claude-code-review.yml) | `contributor-workflow` |
| [copilot-setup-steps](../.github/workflows/copilot-setup-steps.yml) | `contributor-workflow` |
| [openspec](../.github/workflows/openspec.yml) | `change-management` |
