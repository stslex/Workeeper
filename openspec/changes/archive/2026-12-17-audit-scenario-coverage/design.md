# Scenario audit and evidence

## Context

The audit started with 342 scenarios at `5e44a4941`. Independent readers traced product,
runtime and engineering behavior. The remaining review covered history, shared UI and Wear.
Review compared production paths, handler state, persistence and existing test assertions.
A reference to a suite in a baseline design was a starting point for inspection.

## Goals / Non-Goals

Readers can find a test or the missing check for each scenario. This work does not change
application behavior, declare every implementation detail normative, run device acceptance
or claim that every possible outcome has been discovered.

## Decisions

- Retain the 40 original change records. Add new requirements only where source shows a
  reachable behavior or the matrix introduces a new repository check.
- Keep evidence outside the normative text. The four tables use the capability and scenario
  title as a key. Each check has a source link and a searchable symbol or assertion, avoiding
  fragile line numbers. Gaps identify a concrete next test.
- Classify the asserted outcome. A screen that emits an action does not establish a successful
  database write. A policy document alone cannot establish automatic enforcement. A direct
  check can exercise an equivalent example with different data.
- Prefer reviewable Markdown over a generated second copy of the contracts. CI can compare
  keys and check references. Only a reader can determine whether an assertion is sufficient.

## Sources for added requirements

The links identify production files at the audited revision. Each scenario's companion
evidence row points to the specific test or check.

| Contract | Implementation |
| --- | --- |
| `exercise-library` | [AllExercisesScreen.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/all-exercises/src/commonMain/kotlin/io/github/stslex/workeeper/feature/all_exercises/ui/AllExercisesScreen.kt) |
| `training-library` | [AllTrainingsScreen.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/all-trainings/src/commonMain/kotlin/io/github/stslex/workeeper/feature/all_trainings/ui/AllTrainingsScreen.kt) |
| `exercise-editor` | [InputHandler.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/InputHandler.kt) |
| `training-editor` | [InputHandler.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/single-training/src/commonMain/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/InputHandler.kt), [ClickHandler.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/single-training/src/commonMain/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandler.kt), [TrainingRepositoryImpl.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/core/data/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/exercise/training/TrainingRepositoryImpl.kt) |
| `tags` | [TrainingRepositoryImpl.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/core/data/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/exercise/training/TrainingRepositoryImpl.kt) |
| `exercise-images` | [ClickHandler.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandler.kt) |
| `image-viewer` | [ClickHandler.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/image-viewer/src/commonMain/kotlin/io/github/stslex/workeeper/feature/image_viewer/mvi/handler/ClickHandler.kt) |
| `set-tracking` | [LiveSetMutator.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/LiveSetMutator.kt) |
| `adhoc-exercises` | [ExercisePickerHandler.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ExercisePickerHandler.kt) |
| `session-history` | [CommonHandler.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/past-session/src/commonMain/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/CommonHandler.kt) |
| `exercise-charts` | [CommonHandler.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/exercise-chart/src/commonMain/kotlin/io/github/stslex/workeeper/feature/exercise_chart/mvi/handler/CommonHandler.kt) |
| `home-dashboard` | [ClickHandler.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/home/src/commonMain/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandler.kt) |
| `navigation` | [NavigatorEventBus.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/app/common/src/commonMain/kotlin/io/github/stslex/workeeper/navigation/NavigatorEventBus.kt) |
| `app-dialogs` | [AppDialogResolver.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/app-dialogs/impl/src/commonMain/kotlin/io/github/stslex/workeeper/feature/app_dialogs/impl/domain/AppDialogResolver.kt) |
| `user-feedback` | [AppSnackbarModel.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/core/ui/kit/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/kit/snackbar/AppSnackbarModel.kt) |
| `live-workout` | [ClickHandler.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandler.kt) |
| `database-migrations` | [Migration7.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/migration/Migration7.kt) |
| `database-replacement` | [AppRuntime.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/app/app/src/main/java/io/github/stslex/workeeper/runtime/AppRuntime.kt) |
| `drive-auth` | [DriveBackupAuth.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/core/data/backup/google-drive/src/main/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/auth/DriveBackupAuth.kt) |
| `automatic-backup` | [BackupWorker.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/core/data/backup/worker/src/main/kotlin/io/github/stslex/workeeper/core/data/backup/worker/BackupWorker.kt) |
| `drive-export` | [BackupClickHandler.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/settings/src/androidMain/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/BackupClickHandler.kt), [DriveSnapshotStorage.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/core/data/backup/google-drive/src/main/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveSnapshotStorage.kt) |
| `restore-recovery` | [RestoreRecoveryCoordinator.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/recovery/src/main/kotlin/io/github/stslex/workeeper/feature/recovery/domain/RestoreRecoveryCoordinator.kt) |
| `android-host` | [RecoveryActivityState.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/recovery/src/main/kotlin/io/github/stslex/workeeper/feature/recovery/RecoveryActivityState.kt) |
| `ios-replacement` | [IosReplacement.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/app/ios/src/iosMain/kotlin/io/github/stslex/workeeper/app/ios/IosReplacement.kt) |
| `wear-controller` | [WatchSelectionRules.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/runtime/WatchSelectionRules.kt), [WatchRuntimeOwner.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/runtime/WatchRuntimeOwner.kt) |
| `wear-mutations` | [PhoneWorkoutBridgeImpl.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/wear-bridge/src/main/kotlin/io/github/stslex/workeeper/feature/wear_bridge/PhoneWorkoutBridgeImpl.kt) |
| `wear-sync` | [WatchTransportCoordinator.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportCoordinator.kt), [PhoneChangeNotifier.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/feature/wear-bridge/src/main/kotlin/io/github/stslex/workeeper/feature/wear_bridge/transport/PhoneChangeNotifier.kt) |
| `mvi-lifecycle` | [BaseStore.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/core/ui/mvi/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/mvi/BaseStore.kt) |
| `dependency-injection` | [AppGraph.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/app/app/src/main/java/io/github/stslex/workeeper/di/AppGraph.kt) |
| `kmp-targets` | [VerifyKmpNativeTargets.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/build-logic/convention/src/main/kotlin/VerifyKmpNativeTargets.kt) |
| `kmp-ownership` | [VerifyKmpResourceContracts.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/build-logic/convention/src/main/kotlin/VerifyKmpResourceContracts.kt) |
| `static-analysis` | [KmpDeclarationContractsRule.kt](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/lint-rules/src/main/kotlin/io/github/stslex/workeeper/lint_rules/KmpDeclarationContractsRule.kt) |
| `android-build` | [assert_play_bundle.py](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/.github/scripts/assert_play_bundle.py) |
| `pr-verification` | [mockup_gate.yml](https://github.com/stslex/Workeeper/blob/5e44a4941519532f556f2b75c785411b3f1ecc63/.github/workflows/mockup_gate.yml) |
| `change-management` | The matrix check is introduced here in `.github/scripts/check_openspec.py`. |

## Risks / Trade-offs

A reference can remain valid after its assertion weakens. Inspect changed test bodies during
review. Keep suspected defects and environment limits in documentation/openspec-baseline.md.
The numeric coverage split describes the inspected snapshot and is independent of test execution.

## Migration Plan

Publish the tables, checker and contract additions together. If the checker needs adjustment,
preserve the recorded evidence and reproduce the rejected case on a disposable fixture.
