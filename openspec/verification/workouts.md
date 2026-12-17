# Workouts and application screens

[How to read the evidence](README.md) · [Contract index](../coverage.md)

## [workout-start](../specs/workout-start/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| First start | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `startingAnIdleTemplateOpensItsOwnSession` | Starts a template with no active session and checks the live exercise and the active session’s training ID. |
| Same template | Automated | [LiveWorkoutInteractorImplTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt) `startSession reuses an in-progress session for the same training` | The existing session ID returns and no new session is inserted. |
| Unknown activity | Automated | [StartBlankGateTest.kt](../../feature/all-trainings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/mvi/store/StartBlankGateTest.kt) `before the first emission the CTA is withheld not offered` | The initial pending state hides blank start and the companion running-session case checks the same gate. |
| Ready to start | Automated | [AllTrainingsFeatureSceneIosTest.kt](../../feature/all-trainings/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/AllTrainingsFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | The unfiltered empty screen dispatches both create and blank start. |
| Empty draft | Automated | [CommonHandlerExternalWritesTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/CommonHandlerExternalWritesTest.kt) `Init from Quick start creates the ad-hoc session subscribes before its load and shows a later write` | The blank route creates an unnamed ad hoc session with no initial exercises. |
| Single exercise | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `logNowNamesAndSeedsTheNewWorkout` | The Log now button opens the live screen with one matching performed row. The companion blank-name case checks the English fallback. |

## [session-conflicts](../specs/session-conflicts/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Unrelated template | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `OnStartSessionClick reports the persisted active session progress` | Checks progress for a different training, then dismisses or resumes the active UUID. The replacement test holds deletion before checking the new training route. |
| Track Now during a workout | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `sameExerciseStillPromptsAndResumeKeepsRecordedWork` | Log now opens a conflict prompt for an exercise already recorded in the active session. |
| Resume | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `sameExerciseStillPromptsAndResumeKeepsRecordedWork` | Resume opens the live exercise, preserves the active session UUID and retains its exact recorded set. |
| Replace | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `replacement waits for the active session deletion before starting the requested training` | The handler waits for deletion of the active ID before opening the requested training with a new session. |
| Dismiss | Automated | [ClickHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt) `OnConflictDismiss clears pendingConflict` | Executes queued work with a fail-fast delete double. Only the conflict changes and both navigation channels stay empty. |

## [exercise-library](../specs/exercise-library/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Hidden entries | Automated | [ExerciseDaoPagedActiveWithStatsTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/exercise/ExerciseDaoPagedActiveWithStatsTest.kt) `pagedActiveWithStats returns active library exercises sorted by name` | The active page contains only the two reusable exercises from a mixed fixture. |
| Activity statistics | Automated | [ExerciseDaoPagedActiveWithStatsTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/exercise/ExerciseDaoPagedActiveWithStatsTest.kt) `sessionCount counts distinct finished non-skipped sessions` | The count excludes skipped and unfinished occurrences from four sessions. |
| Append error | Automated | [AllExercisesFeatureSceneIosTest.kt](../../feature/all-exercises/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/AllExercisesFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | After the append error and retry control appear, the scene rechecks every earlier row by ID, text and visibility. |
| Filtered empty | Automated | [AllExercisesFeatureSceneIosTest.kt](../../feature/all-exercises/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/AllExercisesFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | A filtered empty page exposes Clear filter and dispatches its action. |
| Batch action | Automated | [ClickHandlerTest.kt](../../feature/all-exercises/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/mvi/handler/ClickHandlerTest.kt) `OnBulkDeleteConfirm opens blocked dialog with archived summary on partial block` | Confirms before invoking bulk archive, then displays the blocked result. ExerciseRepositoryImplDbTest checks that linked rows stay active. |
| Dismissal | Automated | [ClickHandlerTest.kt](../../feature/all-exercises/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/mvi/handler/ClickHandlerTest.kt) `selection exit fires ContextClick` | A tap after exiting selection opens the tapped exercise detail exactly once. |
| Hidden selected exercises | Automated | [AllExercisesFeatureSceneIosTest.kt](../../feature/all-exercises/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/AllExercisesFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | The scene checks the empty selection surface with and without a filter. |

## [exercise-editor](../specs/exercise-editor/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Blank name | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `OnSaveClick with blank name sets nameError without saving — reachable` | A whitespace-only name shows a field error with no saved snapshots after queued work runs. |
| Collision | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `a duplicate-name save re-arms the draft's undos` | Duplicate rejection flags the field and the draft still accepts undo. |
| Confirm | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `OnTypeChangeConfirm commits the switch and clears the weights it warned about` | Confirmation changes the type and clears weights while retaining both rows. |
| Dismiss | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `OnTypeChangeDismiss leaves both the type and the weights alone` | Dismissal retains the weighted type and the original weight. |
| Weight in another template | Automated | [ExerciseRepositoryImplDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/exercise/ExerciseRepositoryImplDbTest.kt) `saving a weightless draft without sets clears weights in a linked template` | A draft without sets saves as weightless and clears only the linked weight in Room. ClickHandlerTest separately checks the immediate switch without a prompt. |
| Cascade failure | Automated | [ExerciseRepositoryImplDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/exercise/ExerciseRepositoryImplDbTest.kt) `saveItem as WEIGHTLESS leaves nothing behind when the cascade throws` | The second plan write fails after the first reaches Room. Rereading both plans and the exercise finds the original values in the host fixture. |
| Discard existing edits | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `OnConfirmDiscard with FLIP_TO_READ restores a plan that was absent` | Discard restores an absent plan and the adjacent saved-plan case checks the original rows. |
| Save pending | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `an undo during the save's write edits nothing` | An undo during the pending save leaves the submitted plan absent. |
| Long exercise description | Automated | [InputHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/InputHandlerTest.kt) `OnDescriptionChange truncates to 2000 chars` | Checks the entire draft at 2,000 characters and the exact retained prefix at 2,001. |

## [tags](../specs/tags/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Late creation | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `createTag resolving to an already-selected tag does not duplicate the chip` | A returned tag with an existing ID leaves exactly one chip. |
| Exercise limit | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `OnTagToggle blocks adding when 10 tags already selected` | The eleventh tag is refused and a limit event is emitted. |
| Last exercise link | Automated | [ExerciseRepositoryImplDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/exercise/ExerciseRepositoryImplDbTest.kt) `a tag still linked by a training survives an exercise save that unlinks it` | The shared tag remains and the unreferenced tag disappears in the same save. |
| Disjoint matches | Automated | [ExerciseDaoPagedActiveWithStatsTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/exercise/ExerciseDaoPagedActiveWithStatsTest.kt) `selected tags form a union without duplicates and clearing restores untagged rows` | Both exercise and training DAO fixtures return both disjoint matches for two tags. |
| Overlapping matches | Automated | [TrainingDaoPagedActiveWithStatsTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/training/TrainingDaoPagedActiveWithStatsTest.kt) `selected tags form a union without duplicates and clearing restores untagged rows` | The two library fixtures each assert one row for an item carrying both tags. |
| Clear | Automated | [TrainingDaoPagedActiveWithStatsTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/training/TrainingDaoPagedActiveWithStatsTest.kt) `selected tags form a union without duplicates and clearing restores untagged rows` | The handler clears the filter. Both DAO fixtures compare the filtered page with the full unfiltered result including untagged items. |
| Shared tag after editing | Automated | [TrainingRepositoryImplDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/training/TrainingRepositoryImplDbTest.kt) `updateTrainingWithPlans prunes its orphaned tag and keeps the exercise-held one` | Checks both orphan removal and preservation in the same update. |

## [exercise-images](../specs/exercise-images/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Gallery | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `gallery launches the photo picker and reads no permission` | The picker launches with zero camera permission checks or temporary capture targets. |
| Permission refused | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `OnPermissionDeniedSettingsClick emits NavigateOpenAppSettings` | The denial dialog emits settings navigation and its companion dismissal case hides the dialog. |
| Picker cancelled | Automated | [CommonHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/CommonHandlerTest.kt) `ImagePickCancelled hides the source dialog without staging a pending image` | Cancellation closes the picker and keeps the attachment unchanged. |
| Successful replacement | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `replacingAnImageSurvivesReopeningTheExercise` | Stubs successful file storage. A real Store replaces an existing attachment in Room and a new Store loads the replacement display path and modification time. |
| Storage failure | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `failedImageWriteKeepsTheDraftAndSkipsTheRowSave` | Out-of-space sends a save error and keeps the original attachment and draft. No exercise write occurs. |
| Failed write | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `a rejected image removal keeps the attachment file and the staged draft` | A rejected removal keeps the draft in edit mode and makes zero file deletions. |
| Cancelled edit | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `cancelling an image removal restores the attachment without deleting its file` | Discard restores the original path and display key without file deletion. |
| Private candidate | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `rejectedImageReplacementDiscardsOnlyPrivateCandidate` | Checks candidate cleanup and draft state. An in-place overwrite needs a separate byte comparison. |

## [image-viewer](../specs/image-viewer/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Read-only detail | Automated | [ImageViewerSceneIosTest.kt](../../feature/image-viewer/src/iosTest/kotlin/io/github/stslex/workeeper/feature/image_viewer/ImageViewerSceneIosTest.kt) `resourcesBranchesAndActionsRenderAndDispatch` | The read-only viewer displays the canvas and omits the action menu. |
| Editable viewer | Automated | [ClickHandlerTest.kt](../../feature/image-viewer/src/commonTest/kotlin/io/github/stslex/workeeper/feature/image_viewer/mvi/handler/ClickHandlerTest.kt) `Replace pops with a REPLACE request and closes the sheet in the same transition` | Replace dispatches only its typed request and the companion Remove case checks the other request. |
| Back | Automated | [NavigationHandlerTest.kt](../../feature/image-viewer/src/commonTest/kotlin/io/github/stslex/workeeper/feature/image_viewer/mvi/handler/NavigationHandlerTest.kt) `Back triggers popBack` | Back pops once with an empty result list. |
| Zoom in | Automated | [ClickHandlerTest.kt](../../feature/image-viewer/src/commonTest/kotlin/io/github/stslex/workeeper/feature/image_viewer/mvi/handler/ClickHandlerTest.kt) `OnDoubleTap from MIN_SCALE jumps to DOUBLE_TAP_TARGET_SCALE and resets offsets` | Checks scale 2.5 independently of production constants and verifies both offsets return to zero. |
| Reset zoom | Automated | [ClickHandlerTest.kt](../../feature/image-viewer/src/commonTest/kotlin/io/github/stslex/workeeper/feature/image_viewer/mvi/handler/ClickHandlerTest.kt) `OnDoubleTap from any scale above MIN_SCALE collapses to MIN_SCALE and resets offsets` | Checks scale 1 independently of production constants and verifies both offsets return to zero. |

## [training-library](../specs/training-library/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Empty catalog | Automated | [AllTrainingsFeatureSceneIosTest.kt](../../feature/all-trainings/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/AllTrainingsFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | The successful unfiltered empty state offers creation and dispatches the create action. |
| Filtered catalog | Automated | [AllTrainingsFeatureSceneIosTest.kt](../../feature/all-trainings/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/AllTrainingsFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | The filtered empty state exposes Clear filter and dispatches its action. |
| Selection | Automated | [ClickHandlerTest.kt](../../feature/all-trainings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/mvi/handler/ClickHandlerTest.kt) `toggling an item inside selection fires ContextClick not LongPress` | A long press and an ordinary tap select both IDs together. |
| Protected template | Automated | [TrainingRepositoryImplDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/training/TrainingRepositoryImplDbTest.kt) `bulkArchive archives allowed and surfaces blocked names when active session present` | The database archives the eligible template and keeps the active one unarchived. |
| Dismiss | Automated | [ClickHandlerTest.kt](../../feature/all-trainings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/mvi/handler/ClickHandlerTest.kt) `OnBulkDeleteDismiss clears pending delete` | Cancel clears the confirmation without scheduling work or calling archive. |
| Hidden selected templates | Automated | [AllTrainingsFeatureSceneIosTest.kt](../../feature/all-trainings/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/AllTrainingsFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | The scene checks the selection count and filter control. |

## [training-editor](../specs/training-editor/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| No exercises | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `OnSaveClick with empty exercises emits ShowSaveError — reachable` | Saving a named template without exercises emits a save error. |
| Missing name | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `OnSaveClick with blank name flips nameError — reachable` | Submitting spaces and a tab raises the field error. |
| Plan removal | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `OnExercisePlanAction removing the last set normalizes to null` | Removing the final set leaves a null card plan and an empty summary. |
| Discard | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `OnConfirmDiscard restores the positions a reorder changed` | Discarding after a reorder and a set addition restores both positions and both original plans. |
| Successful write | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `a stale exercise undo after save flipped to read edits nothing` | Replaying an exercise undo in the post-save read state leaves the removed card absent. |
| Failed write | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `a failed save re-arms the draft's undos` | After a simulated write failure an undo restores the removed set. |
| Long training description | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `training description keeps the first 2000 characters at and beyond the limit` | Checks the entire draft at 2,000 characters and the exact retained prefix at 2,001. |
| Restore removed card | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `a set undo whose card was already removed waits for the card` | Checks delayed set restoration on the original card. |
| Add a fresh card | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `a picker re-add discards the stash for the returned card` | Verifies that a new selection cannot inherit a discarded undo. |
| Plan write fails | Automated | [TrainingRepositoryImplDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/training/TrainingRepositoryImplDbTest.kt) `updateTrainingWithPlans leaves nothing behind when a plan write throws` | The database test forces a failure inside the transaction. |

## [plan-editor](../specs/plan-editor/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Type warning | Automated | [ClickHandlerTest.kt](../../feature/plan-editor/src/commonTest/kotlin/io/github/stslex/workeeper/feature/plan_editor/mvi/handler/ClickHandlerTest.kt) `OnTypeToggle WEIGHTED to WEIGHTLESS with weighted draft opens confirm dialog` | A weighted row holds the current type pending explicit confirmation. |
| Non-destructive switch | Automated | [ClickHandlerTest.kt](../../feature/plan-editor/src/commonTest/kotlin/io/github/stslex/workeeper/feature/plan_editor/mvi/handler/ClickHandlerTest.kt) `OnTypeToggle WEIGHTLESS to WEIGHTED applies new type silently regardless of draft` | The weighted type takes effect with no warning dialog. |
| Live workout | Automated | [PlanEditorFeatureSceneIosTest.kt](../../feature/plan-editor/src/iosTest/kotlin/io/github/stslex/workeeper/feature/plan_editor/PlanEditorFeatureSceneIosTest.kt) `resourcesBranchesAndActionsRenderAndDispatch` | Switches from an exercise to a performed row, observes the toggle disappear and dispatches AddSet from the remaining controls. |
| Back while confirming | Automated | [ClickHandlerTest.kt](../../feature/plan-editor/src/commonTest/kotlin/io/github/stslex/workeeper/feature/plan_editor/mvi/handler/ClickHandlerTest.kt) `OnBackClick with open dialog dismisses dialog before propagating` | Back clears the warning and pending change without dispatching navigation. |
| Discard | Automated | [ClickHandlerTest.kt](../../feature/plan-editor/src/commonTest/kotlin/io/github/stslex/workeeper/feature/plan_editor/mvi/handler/ClickHandlerTest.kt) `OnConfirmDiscard closes the sheet and navigates back without persisting` | Discard sends plain Back and records no save request. |
| Save | Automated | [NavigationResultTest.kt](../../app/app/src/androidTest/kotlin/io/github/stslex/workeeper/app/NavigationResultTest.kt) `planEditorSaveReachesTheLiveSessionThatOpenedIt` | Saving a new set returns to the live caller and changes its previously empty plan label. |

## [exercise-plans](../specs/exercise-plans/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Deliberately empty | Automated | [LiveWorkoutInteractorImplTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt) `loadSession with non-adhoc training and empty plan returns empty without adhocPlans fallback` | An explicit empty plan remains empty and the fallback lookup is never called. |
| No plan value | Automated | [LiveWorkoutInteractorImplTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt) `loadSession with non-adhoc training and null trainingExercise plan falls back to batch adhocPlans` | A null template value loads the default set with its weight, reps and type. |
| One-off | Automated | [LiveWorkoutInteractorImplTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt) `loadSession reads isPlanAttached from key presence not from plan nullability` | An exercise lacking a template row loads its default set while remaining detached. The attached null-plan control stays attached. |

## [live-workout](../specs/live-workout/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Missing session | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `missingWorkoutReportsFailureAndReturnsHome` | Navigates to a missing UUID in the mounted app, checks the error message, Home and removal of the live screen. |
| Picker open | Automated | [ClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt) `backDismissesOnlyTheExercisePicker` | Back reaches the actual picker handler. The prior workout state returns with no navigation or background work. |
| Leave | Automated | [RouteReachabilityTest.kt](../../app/app/src/androidTest/kotlin/io/github/stslex/workeeper/app/RouteReachabilityTest.kt) `liveWorkoutIsReEnteredThroughTheActiveSessionBanner` | The device test leaves a blank session and reopens it via the active-session banner. |
| Return from skip | Automated | [ClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt) `OnSkipExercise on a skipped exercise returns it to the session` | Returning a skipped exercise retains its logged set and persists the cleared skip flag. |
| Completed card | Automated | [ClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt) `OnExerciseHeaderClick toggles expansion for DONE exercises` | Checks DONE after expansion and again after collapse. |
| Extra draft | Automated | [ExerciseDoneRuleTest.kt](../../feature/live-workout/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/ExerciseDoneRuleTest.kt) `live and load diverge when a draft fills an extra visible row` | A visible unchecked draft keeps the live completion predicate false. |
| Reload | Automated | [ExerciseDoneRuleTest.kt](../../feature/live-workout/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/ExerciseDoneRuleTest.kt) `live and load diverge when a draft fills an extra visible row` | The same performed position becomes complete when evaluated without the transient row. |
| Concurrent load | Automated | [CommonHandlerExternalWritesTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/CommonHandlerExternalWritesTest.kt) `Init - a write delivered between the load's read and its apply is shown after the load` | A write during the gated initial read appears after load and a companion replay test checks ordering. |
| Undo after external write | Automated | [CommonHandlerExternalWritesTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/CommonHandlerExternalWritesTest.kt) `B - a write for a soft-deleted exercise patches only the undo window` | An external write patches the restore snapshot while the removed row stays hidden. |
| Already skipped on the watch | Automated | [ClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt) `P14 - a watch skip that lands while the menu shows Skip exercise survives the tap and nothing is written` | Simulates a remote skip before the local menu action. |

## [set-tracking](../specs/set-tracking/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| First edit | Automated | [InputHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/InputHandlerTest.kt) `OnSetRepsChange updates draft map for the targeted set` | The first reps edit keeps the planned weight and set type. |
| Additional row | Automated | [LiveSetDraftBehaviorTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/LiveSetDraftBehaviorTest.kt) `OnAddSet creates a draft at next position seeded from last known set` | The next draft copies the previous row and an adjacent case checks an empty fallback. |
| Missing input | Automated | [ClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt) `OnSetMarkDone without reps shows the copy's error without a launch` | Missing repetitions emit an error and start no write. |
| Uncheck | Automated | [LiveSetMutatorTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/LiveSetMutatorTest.kt) `applySetUnchecked restores draft from user values when the row was a modified plan set` | Unchecking removes the performed entry and restores the edited values in a draft. |
| Dismiss | Automated | [DialogClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/DialogClickHandlerTest.kt) `OnResetSetsDismiss hides the dialog` | A populated set list remains identical after dismissing the reset prompt. |
| Confirm | Automated | [DialogClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/DialogClickHandlerTest.kt) `OnResetSetsConfirm clears performed sets and calls resetExerciseSets` | Confirmation empties the performed rows and issues one reset for that exercise. |
| Edited planned set | Automated | [LiveSetMutatorTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/LiveSetMutatorTest.kt) `applySetUnchecked restores draft from user values when the row was a modified plan set` | Checks that the recorded values take precedence over the original plan. |
| Extra set | Automated | [LiveSetMutatorTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/LiveSetMutatorTest.kt) `applySetUnchecked restores draft from user values for a set added beyond plan via Add Set` | Checks restoration at a position with no plan row. |
| Only row | Automated | [LiveSetMutatorTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/LiveSetMutatorTest.kt) `applyRemoveLastSet refuses to go below one row` | Checks the single-row guard. |
| Shorter visible list | Automated | [LiveSetMutatorTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/LiveSetMutatorTest.kt) `applyRemoveLastSet truncates below the plan without touching it` | The mutation changes visible positions independently of the stored plan. |

## [workout-completion](../specs/workout-completion/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Nothing logged | Automated | [ClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt) `OnFinishClick on an empty session opens the empty-finish dialog from the copy in one write` | Invokes finish for both empty sessions. Both offer continue and only the ad hoc session allows discard. |
| Missing name | Automated | [DialogClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/DialogClickHandlerTest.kt) `OnFinishNameChange with blank text sets the required error and disables confirm` | A space-only draft sets the required error and disables confirmation. |
| Failure | Automated | [SessionRepositoryImplFinishAtomicDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplFinishAtomicDbTest.kt) `finishSessionAtomic rolls back state, name, and graduation when an inner write throws` | Injected graduation failure rolls back the transaction. DialogClickHandlerTest checks FinishFailed feedback and absence of a saved notice when finishing throws. |
| Reusable training | Automated | [SessionRepositoryImplFinishAtomicDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplFinishAtomicDbTest.kt) `finishSessionAtomic flips state to FINISHED and graduates the ad-hoc training` | One finish transaction marks the session finished and clears the ad hoc training flag. |
| Failed graduation | Automated | [SessionRepositoryImplFinishAtomicDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplFinishAtomicDbTest.kt) `finishSessionAtomic rolls back state, name, and graduation when an inner write throws` | A graduation exception restores the active session, original name and ad hoc status. |
| Concurrent disappearance | Automated | [DialogClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/DialogClickHandlerTest.kt) `OnFinishConfirm null result surfaces FinishMissingSession` | A missing finish result clears the pending flag and emits the missing-session error. |
| Shorter session | Automated | [LiveWorkoutInteractorImplTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt) `finishSession replaces a three set template with the single performed set` | The atomic finish receives exactly the performed set for the attached template and exercise. |
| Skip | Automated | [LiveWorkoutInteractorImplTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt) `finishSession sends PlanUpdate per non-skipped exercise and finishes atomically` | A skipped exercise with a recorded set contributes neither a plan update nor a logged set to the finish summary. |
| Detached exercise | Automated | [LiveWorkoutInteractorImplTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt) `finishSession routes a one-off plan to the exercise instead of the training` | A logged exercise absent from the template produces an exercise-level plan update. |
| Template cancellation | Automated | [LiveWorkoutInteractorImplTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt) `cancelSession on library training only deletes the session` | Cancelling a library workout deletes its session and never discards the training. |

## [adhoc-exercises](../specs/adhoc-exercises/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Duplicate tap | Automated | [ExercisePickerHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ExercisePickerHandlerTest.kt) `OnExerciseSelect is no-op when add is already in flight` | The handler ignores selection while an insertion is pending. |
| Blank creation | Automated | [ExercisePickerHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ExercisePickerHandlerTest.kt) `OnCreateNewExercise with blank name is no-op` | Whitespace does not dispatch creation. |
| Detach | Automated | [ClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt) `OnToggleOneOff detaches an attached exercise and persists the flip` | Checks both the retained exercise and the attachment write. |
| Finish with a new exercise | Automated | [SessionRepositoryImplPlanAttachedDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplPlanAttachedDbTest.kt) `finishSessionAtomic graduates an inline exercise added as a one-off` | The database check verifies promotion even without a template link. |
| Undo | Automated | [ClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt) `undo of a deleted exercise restores it without any DB delete` | Checks restored state and the absence of a delete call. |
| Timeout | Automated | [LiveWorkoutFeatureSceneIosTest.kt](../../feature/live-workout/src/iosTest/kotlin/io/github/stslex/workeeper/feature/live_workout/LiveWorkoutFeatureSceneIosTest.kt) `OnUndoTimeout(undo.id)` | Advances the toast clock across five seconds and checks one timeout for its ID. ClickHandlerTest verifies the deferred delete on that timeout. |
| Existing name | Automated | [ExercisePickerHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ExercisePickerHandlerTest.kt) `loadResults_exactMatchCaseInsensitive_hidesCreateCta` | Case-insensitive exact match retains the existing exercise ID and name while hiding creation. |
| New name | Automated | [ExercisePickerHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ExercisePickerHandlerTest.kt) `loadResults_partialMatch_showsCreateCta` | Checks that partial results leave creation available. |

## [session-history](../specs/session-history/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| From history | Automated | [NavigationHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/NavigationHandlerTest.kt) `OpenPastSession navigates to PastSession with the session uuid` | Checks the route and selected identifier after the Home handler forwards the tap. |
| Retry | Automated | [CommonHandlerTest.kt](../../feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/CommonHandlerTest.kt) `Init failure switches to LoadFailed phase` | Routes Retry through ClickHandler and CommonHandler. After a failed flow the second request uses the same ID and loads successfully. |
| Multiple edits | Automated | [InputHandlerTest.kt](../../feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/InputHandlerTest.kt) `rapid valid inputs debounce to a single persist with the latest value` | Checks write count and the final edited value. |
| Invalid follow-up | Automated | [InputHandlerTest.kt](../../feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/InputHandlerTest.kt) `invalid follow-up input cancels in-flight persist` | An invalid edit suppresses the previously scheduled write. |
| Write failure | Automated | [InputHandlerTest.kt](../../feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/InputHandlerTest.kt) `persist failure reverts to the last saved set and emits SaveFailedSnackbar` | Checks the restored row and failure event. |
| Reorder | Automated | [ClickHandlerTest.kt](../../feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/ClickHandlerTest.kt) `reorderUpdatesPositionsAndPersistsTheSameOrder` | Moves a set, verifies each displayed position and the order sent for persistence. SetRepositoryImplDbTest checks the position writes. |
| Dismiss deletion | Automated | [ClickHandlerTest.kt](../../feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/ClickHandlerTest.kt) `dismissingDeletionKeepsTheLoadedSession` | Dismissing a real confirmation preserves loaded detail and produces neither a delete call nor navigation. |
| Live detail update | Automated | [CommonHandlerTest.kt](../../feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/CommonHandlerTest.kt) `a re-emission carries the user's open set instead of reseeding` | Verifies that a second emission does not reapply the initial expansion. |

## [personal-records](../specs/personal-records/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Missing weight | Automated | [PrRuleParityTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/personal_record/PrRuleParityTest.kt) `every PR site names the same set` | Includes weighted candidates with no weight and no eligible record. |
| First eligible effort | Automated | [PrComparatorTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/sets/PrComparatorTest.kt) `weighted null baseline beats by any non-zero candidate` | A first qualifying weighted effort beats an absent incumbent. |
| Equal loads | Automated | [SessionDaoPersonalRecordTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/session/SessionDaoPersonalRecordTest.kt) `getPersonalRecord weighted picks heaviest weight then most reps then earliest finish` | The query orders equal weights by repetitions. |
| Equal attempts | Automated | [PrRuleParityTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/personal_record/PrRuleParityTest.kt) `every PR site names the same set` | Shared fixtures cover earlier finish and lower position within one session. |

## [exercise-charts](../specs/exercise-charts/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| No explicit target | Automated | [CommonHandlerTest.kt](../../feature/exercise-chart/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise_chart/mvi/handler/CommonHandlerTest.kt) `Init with null and last-trained available loads its chart` | Checks selection and loading of the most recently trained exercise. |
| Insufficient history | Automated | [CommonHandlerTest.kt](../../feature/exercise-chart/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise_chart/mvi/handler/CommonHandlerTest.kt) `loadChart with a single point is sub-threshold — empty state no readout` | Only one point produces an empty state without a readout. |
| Same day | Automated | [ChartFolderTest.kt](../../feature/exercise-chart/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise_chart/domain/ChartFolderTest.kt) `two same-day sessions remain separate for every metric` | Distinct sessions stay in completion order under every aggregation. |
| Missing weight | Automated | [ChartFolderTest.kt](../../feature/exercise-chart/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise_chart/domain/ChartFolderTest.kt) `session volume excludes ineligible sets from the sum but not from setCount` | The sum excludes an unplottable set while the count includes it. |
| Weighted session | Automated | [ChartFolderTest.kt](../../feature/exercise-chart/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise_chart/domain/ChartFolderTest.kt) `two same-day sessions remain separate for every metric` | A two-set fixture checks heaviest load, best volume and total volume together using equivalent values. |
| Weightless total | Automated | [ChartFolderTest.kt](../../feature/exercise-chart/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise_chart/domain/ChartFolderTest.kt) `weightless session volume sums reps` | Uses eight and twelve repetitions to verify addition without a weight. |
| Late response | Automated | [CommonHandlerTest.kt](../../feature/exercise-chart/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise_chart/mvi/handler/CommonHandlerTest.kt) `a response whose metric no longer matches the live state is dropped` | Changes the metric before delivering the earlier result. |

## [home-dashboard](../specs/home-dashboard/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Active session | Automated | [ClickHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt) `OnActiveSessionClick consumes OpenLiveWorkoutResume with the session uuid` | Resume carries the active session ID. |
| No active session | Automated | [ClickHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt) `OnActiveSessionClick is a no-op when no active session` | A stale tap produces no action. |
| See all | Automated | [ClickHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt) `OnPickerSeeAllClick hides picker and consumes OpenAllTrainings` | Checks the hidden picker and one request for the training library. |
| Switch sheets | Automated | [ClickHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt) `OnModeLabelClick while the training picker is up replaces the sheet` | Only the new sheet remains in state. |
| Choose mode | Automated | [ClickHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt) `OnModeSelected hides the sheet and persists the MAPPED mode through the interactor` | Checks dismissal and the mapped preference sent for persistence. |

## [start-card](../specs/start-card/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Double session | Automated | [ObserveWeekReadoutUseCaseTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/domain/usecase/ObserveWeekReadoutUseCaseTest.kt) `counts every session and collapses same-day sessions into one trained day` | Workout count and unique weekdays are checked separately. |
| Midnight | Automated | [ObserveStartCardReadoutUseCaseTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/domain/usecase/ObserveStartCardReadoutUseCaseTest.kt) `DAYS_SINCE_LAST measures calendar days and anchors on the last session` | The fixture crosses three midnights in fewer than 72 hours. |
| Forgotten template | Automated | [ClickHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt) `OnStartActionClick under a Forgotten body starts THAT training no picker` | Checks the chosen template and hidden picker. |
| No suggestion | Automated | [ClickHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt) `OnStartActionClick under an Empty body opens the picker instead` | An empty suggestion opens selection without starting a workout. |

## [settings](../specs/settings/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Reopen | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `settingsPersistTheChoiceAndForwardBothExternalLinks` | Selects Lagging Groups over Week, observes the DataStore write, leaves Settings and checks the selected mark on reentry. |
| Obsolete preference | Automated | [SettingsInteractorImplTest.kt](../../feature/settings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/settings/domain/SettingsInteractorImplTest.kt) `observeStartCardMode returns WEEK for unknown stored value` | The unknown encoding maps to the weekly mode. |
| Open archive | Automated | [SettingsNavigationHandlerTest.kt](../../feature/settings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/SettingsNavigationHandlerTest.kt) `OpenArchive navigates to Screen Archive` | Checks the Archive route forwarded by the click handler. |
| External information | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `settingsPersistTheChoiceAndForwardBothExternalLinks` | A license tap in the mounted app sends the exact LICENSE URL to the iOS URI handler. |
| Unavailable provider | Automated | [SettingsUnavailableBackupTest.kt](../../feature/settings/src/iosTest/kotlin/io/github/stslex/workeeper/feature/settings/SettingsUnavailableBackupTest.kt) `allBackupActionsLeaveStateAndEventsUnchanged` | The unavailable handler processes the backup actions without UI effects. |

## [archive](../specs/archive/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Linked exercise | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `linkedExerciseExplainsArchiveBlockAndStaysActive` | A linked exercise shows its blocking template by name and remains in the active query. |
| Restore item | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `archiveActionsOnlyChangeTheSelectedTraining` | Restoring a template clears its archived flag, returns its ID in the active query and offers Undo. |
| Undo | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `archiveActionsOnlyChangeTheSelectedTraining` | Taps Undo and checks the selected record is archived again while the other record is unchanged. |

## [permanent-deletion](../specs/permanent-deletion/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Reconsider | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `undoAfterConfirmKeepsTheExercisePastTheWindow` | Confirms permanent deletion, invokes the displayed Undo semantics action, advances the clock and rereads the original exercise. |
| Protected exercise | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `finishedSessionHidesExerciseDeletion` | A finished session references the exercise. Its rendered menu offers archive and hides permanent deletion. |
| Confirm deletion | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `permanent delete replaces the menu with its confirm in one write` | The prompt alone does nothing. Confirmation deletes the requested ID and navigates back without an undo action. |
| Dismiss | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `archiveActionsOnlyChangeTheSelectedTraining` | Cancel leaves the target archived and available for another menu action. |
| Confirm | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `archiveActionsOnlyChangeTheSelectedTraining` | After confirmation the archive count drops, the target leaves the list and the database row is gone. |

## [navigation](../specs/navigation/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Repeat tap | Automated | [AppRootIosTest.kt](../../app/common/src/iosTest/kotlin/io/github/stslex/workeeper/AppRootIosTest.kt) `tappingTheTopTabTwiceKeepsOneEntry` | Executes both commands through the composition bridge and checks the actual stack after each tap. |
| Root back | Automated | [AppRootIosTest.kt](../../app/common/src/iosTest/kotlin/io/github/stslex/workeeper/AppRootIosTest.kt) `rootBackFallsThroughToThePlatformAndLeavesHomeMounted` | The shared host consumes child back. At Home the dispatcher fallback runs once and Home stays visible. |
| Return from a saved plan | Automated | [StoreProcessorSceneIosTest.kt](../../core/ui/mvi/src/iosTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreProcessorSceneIosTest.kt) `planResultIsConsumedOnceAcrossCallerRecreation` | NavResults.OnResult delivers true once, clears the channel and stays silent when the caller mounts again. |
| No result | Automated | [AppRootIosTest.kt](../../app/common/src/iosTest/kotlin/io/github/stslex/workeeper/AppRootIosTest.kt) `leavingAPlanWithoutSavingPopsWithoutAResult` | Plan editor ClickHandlerTest and NavigationHandlerTest check discard and ordinary pop. The bridge leaves the result empty and StoreProcessorSceneIosTest checks silence. |
| Abandoned result | Automated | [NavigatorEventBusTest.kt](../../app/common/src/androidHostTest/kotlin/io/github/stslex/workeeper/navigation/NavigatorEventBusTest.kt) `plain popBack clears a pending result` | Exercises the plain pop command with a populated channel. |
| Independent destinations | Automated | [NavigatorEventBusTest.kt](../../app/common/src/androidHostTest/kotlin/io/github/stslex/workeeper/navigation/NavigatorEventBusTest.kt) `popBackWithResult does not clear other pending channels` | Checks preservation of the other channel. |

## [app-dialogs](../specs/app-dialogs/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Competing messages | Automated | [AppDialogResolverTest.kt](../../feature/app-dialogs/impl/src/commonTest/kotlin/io/github/stslex/workeeper/feature/app_dialogs/impl/domain/AppDialogResolverTest.kt) `RestoreFailure outranks every other variant when all flags are set` | The resolver chooses failure among all pending variants. |
| Delayed dismissal | Automated | [AppDialogRepositoryTest.kt](../../feature/app-dialogs/impl/src/commonTest/kotlin/io/github/stslex/workeeper/feature/app_dialogs/impl/data/AppDialogRepositoryTest.kt) `new terminal owner replaces identical payload and stale dismiss preserves it` | The newer notice survives dismissal by its predecessor. |
| Process restart | Automated | [ReplacementRowsTests.swift](../../iosApp/WorkeeperUITests/ReplacementRowsTests.swift) `testNormalLaunchRecoversExactTrainingAndExercise` | Terminates after the pending notice appears, requires it again on a fresh process, acknowledges it and checks absence on the next launch. |
| Unrecognized reason | Automated | [AppDialogResolverTest.kt](../../feature/app-dialogs/impl/src/commonTest/kotlin/io/github/stslex/workeeper/feature/app_dialogs/impl/domain/AppDialogResolverTest.kt) `RestoreFailure with unparseable reason name falls back to Unknown` | Checks fallback for an unrecognized enum value. |

## [user-feedback](../specs/user-feedback/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Language change | Automated | [ComposeStringResolverTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/strings/ComposeStringResolverTest.kt) `resolvesTheRussianCatalog` | Checks the localized catalog through the Android resolver. |
| Long press | Automated | [ClickHandlerTest.kt](../../feature/all-exercises/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/mvi/handler/ClickHandlerTest.kt) `long press inside selection fires ContextClick not a second LongPress` | The selection tests distinguish initial long press from toggling a further item. |
| Undo action | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `archiveActionsOnlyChangeTheSelectedTraining` | The real snackbar dispatches undo for the selected template and leaves a second archived record intact. |
| Corrected field | Automated | [AccessibilitySemanticsTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/components/AccessibilitySemanticsTest.kt) `accessibilityPropertiesTheRebuildsCouldDrop` | Corrects the same field in composition and checks its error semantics disappear while the label remains. |
| List boundary | Automated | [AccessibilitySemanticsTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/components/AccessibilitySemanticsTest.kt) `accessibilityPropertiesTheRebuildsCouldDrop` | First-row semantics contain Move down and omit Move up. |
| Timeout without a choice | Automated | [SnackbarOutcomeTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/snackbar/SnackbarOutcomeTest.kt) `a timed-out show — null — is a dismissal, and commits` | Checks timeout dispatch independently of an explicit dismissal. |
