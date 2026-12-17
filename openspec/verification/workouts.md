# Workouts and application screens

[How to read the evidence](README.md) · [Contract index](../coverage.md)

## [workout-start](../specs/workout-start/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| First start | Partial | [NavigationHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/NavigationHandlerTest.kt) `OpenLiveWorkoutFresh navigates to LiveWorkout with the training uuid` | The route carries the requested template, but this test bypasses the no-session decision. |
| Same template | Automated | [LiveWorkoutInteractorImplTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt) `startSession reuses an in-progress session for the same training` | The existing session ID returns and no new session is inserted. |
| Unknown activity | Automated | [StartBlankGateTest.kt](../../feature/all-trainings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/mvi/store/StartBlankGateTest.kt) `before the first emission the CTA is withheld not offered` | The initial pending state hides blank start and the companion running-session case checks the same gate. |
| Ready to start | Automated | [AllTrainingsFeatureSceneIosTest.kt](../../feature/all-trainings/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/AllTrainingsFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | The unfiltered empty screen dispatches both create and blank start. |
| Empty draft | Automated | [CommonHandlerExternalWritesTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/CommonHandlerExternalWritesTest.kt) `Init from Quick start creates the ad-hoc session subscribes before its load and shows a later write` | The blank route creates an unnamed ad hoc session with no initial exercises. |
| Single exercise | Partial | [SessionRepositoryImplWriteDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplWriteDbTest.kt) `createAdhocSession inserts an isAdhoc training plus session and seeds plan and performed rows` | Ad hoc creation persists the supplied exercises and name, but Track Now selection and the localized fallback are untested. |

## [session-conflicts](../specs/session-conflicts/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Unrelated template | Partial | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `OnStartSessionClick reports the persisted active session progress` | Persisted progress reaches the conflict dialog, but this test does not check all three choices. |
| Track Now during a workout | Partial | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `OnTrackNowClick reports the persisted active session progress` | A stubbed conflict displays progress without checking whether the session already includes the exercise. |
| Resume | Partial | [ClickHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt) `OnConflictResume consumes OpenLiveWorkoutResume with the active session uuid` | Resume routes to the active ID without asserting the recorded sets are restored. |
| Replace | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `replacement waits for the active session deletion before starting the requested training` | The handler waits for deletion of the active ID before opening the requested training with a new session. |
| Dismiss | Partial | [ClickHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt) `OnConflictDismiss clears pendingConflict` | Dismissal clears the pending dialog without asserting that no deletion or navigation occurs. |

## [exercise-library](../specs/exercise-library/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Hidden entries | Automated | [ExerciseDaoPagedActiveWithStatsTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/exercise/ExerciseDaoPagedActiveWithStatsTest.kt) `pagedActiveWithStats returns active library exercises sorted by name` | The active page contains only the two reusable exercises from a mixed fixture. |
| Activity statistics | Automated | [ExerciseDaoPagedActiveWithStatsTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/exercise/ExerciseDaoPagedActiveWithStatsTest.kt) `sessionCount counts distinct finished non-skipped sessions` | The count excludes skipped and unfinished occurrences from four sessions. |
| Append error | Partial | [AllExercisesFeatureSceneIosTest.kt](../../feature/all-exercises/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/AllExercisesFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | The error and retry appear inside the list, but earlier rows are not rechecked after the failure. |
| Filtered empty | Automated | [AllExercisesFeatureSceneIosTest.kt](../../feature/all-exercises/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/AllExercisesFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | A filtered empty page exposes Clear filter and dispatches its action. |
| Batch action | Partial | [ExerciseRepositoryImplDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/exercise/ExerciseRepositoryImplDbTest.kt) `bulkArchive archives allowed exercises and surfaces blocked names` | The database protects linked exercises, but this test bypasses the confirmation sequence. |
| Dismissal | Partial | [ClickHandlerTest.kt](../../feature/all-exercises/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/mvi/handler/ClickHandlerTest.kt) `selection exit fires ContextClick` | The exit action checks haptics only and never taps an exercise after exiting. |
| Hidden selected exercises | Automated | [AllExercisesFeatureSceneIosTest.kt](../../feature/all-exercises/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/AllExercisesFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | The scene checks the empty selection surface with and without a filter. |

## [exercise-editor](../specs/exercise-editor/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Blank name | Partial | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `OnSaveClick with blank name sets nameError without saving — reachable` | The empty string sets a field error, but whitespace-only input and zero writes need explicit checks. |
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
| Disjoint matches | Partial | [ExerciseDaoPagedActiveWithStatsTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/exercise/ExerciseDaoPagedActiveWithStatsTest.kt) `pagedActiveWithStatsByTags filters by tag with stats preserved` | A single tag restricts exercise rows, but the two-library union needs an automated multi-tag fixture. |
| Overlapping matches | Partial | [TrainingDaoPagedActiveWithStatsTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/training/TrainingDaoPagedActiveWithStatsTest.kt) `pagedActiveWithStatsByTags filters by tag membership` | A single match is covered, but neither library checks a row matching two selected tags at once. |
| Clear | Partial | [ClickHandlerTest.kt](../../feature/all-exercises/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/mvi/handler/ClickHandlerTest.kt) `OnClearTagFilter empties the whole filter in one act` | Clearing removes all selected IDs without checking the resulting page in both libraries. |
| Shared tag after editing | Automated | [TrainingRepositoryImplDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/training/TrainingRepositoryImplDbTest.kt) `updateTrainingWithPlans prunes its orphaned tag and keeps the exercise-held one` | Checks both orphan removal and preservation in the same update. |

## [exercise-images](../specs/exercise-images/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Gallery | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `gallery launches the photo picker and reads no permission` | The picker launches with zero camera permission checks or temporary capture targets. |
| Permission refused | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `OnPermissionDeniedSettingsClick emits NavigateOpenAppSettings` | The denial dialog emits settings navigation and its companion dismissal case hides the dialog. |
| Picker cancelled | Automated | [CommonHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/CommonHandlerTest.kt) `ImagePickCancelled hides the source dialog without staging a pending image` | Cancellation closes the picker and keeps the attachment unchanged. |
| Successful replacement | Partial | [TrainingPersistenceTests.swift](../../iosApp/WorkeeperUITests/TrainingPersistenceTests.swift) `testPickedImageSurvivesRelaunchInPreviewAndViewer` | A new attachment survives relaunch, but this flow never replaces an existing photo. |
| Storage failure | Partial | [HostWindowTests.swift](../../iosApp/WorkeeperTests/HostWindowTests.swift) `testImageReplacementAndSandboxRelocation` | Disk failure is injected in iOS storage without checking editor feedback or skipped database writes. |
| Failed write | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `a rejected image removal keeps the attachment file and the staged draft` | A rejected removal keeps the draft in edit mode and makes zero file deletions. |
| Cancelled edit | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `cancelling an image removal restores the attachment without deleting its file` | Discard restores the original path and display key without file deletion. |
| Private candidate | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `rejectedImageReplacementDiscardsOnlyPrivateCandidate` | Checks candidate cleanup and draft state. An in-place overwrite needs a separate byte comparison. |

## [image-viewer](../specs/image-viewer/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Read-only detail | Automated | [ImageViewerSceneIosTest.kt](../../feature/image-viewer/src/iosTest/kotlin/io/github/stslex/workeeper/feature/image_viewer/ImageViewerSceneIosTest.kt) `resourcesBranchesAndActionsRenderAndDispatch` | The read-only viewer displays the canvas and omits the action menu. |
| Editable viewer | Automated | [ClickHandlerTest.kt](../../feature/image-viewer/src/commonTest/kotlin/io/github/stslex/workeeper/feature/image_viewer/mvi/handler/ClickHandlerTest.kt) `Replace pops with a REPLACE request and closes the sheet in the same transition` | Replace dispatches only its typed request and the companion Remove case checks the other request. |
| Back | Automated | [NavigationHandlerTest.kt](../../feature/image-viewer/src/commonTest/kotlin/io/github/stslex/workeeper/feature/image_viewer/mvi/handler/NavigationHandlerTest.kt) `Back triggers popBack` | Back pops once with an empty result list. |
| Zoom in | Partial | [ClickHandlerTest.kt](../../feature/image-viewer/src/commonTest/kotlin/io/github/stslex/workeeper/feature/image_viewer/mvi/handler/ClickHandlerTest.kt) `OnDoubleTap from MIN_SCALE jumps to DOUBLE_TAP_TARGET_SCALE and resets offsets` | The test uses the production zoom constant. Independently assert a factor of 2.5. |
| Reset zoom | Partial | [ClickHandlerTest.kt](../../feature/image-viewer/src/commonTest/kotlin/io/github/stslex/workeeper/feature/image_viewer/mvi/handler/ClickHandlerTest.kt) `OnDoubleTap from any scale above MIN_SCALE collapses to MIN_SCALE and resets offsets` | The offsets and production minimum are checked. Assert the numeric scale independently. |

## [training-library](../specs/training-library/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Empty catalog | Automated | [AllTrainingsFeatureSceneIosTest.kt](../../feature/all-trainings/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/AllTrainingsFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | The successful unfiltered empty state offers creation and dispatches the create action. |
| Filtered catalog | Automated | [AllTrainingsFeatureSceneIosTest.kt](../../feature/all-trainings/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/AllTrainingsFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | The filtered empty state exposes Clear filter and dispatches its action. |
| Selection | Partial | [ClickHandlerTest.kt](../../feature/all-trainings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/mvi/handler/ClickHandlerTest.kt) `toggling an item inside selection fires ContextClick not LongPress` | A second toggle checks haptics without checking the two selected IDs after the gesture sequence. |
| Protected template | Automated | [TrainingRepositoryImplDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/training/TrainingRepositoryImplDbTest.kt) `bulkArchive archives allowed and surfaces blocked names when active session present` | The database archives the eligible template and keeps the active one unarchived. |
| Dismiss | Partial | [ClickHandlerTest.kt](../../feature/all-trainings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/mvi/handler/ClickHandlerTest.kt) `OnBulkDeleteDismiss clears pending delete` | Dismissal clears pending confirmation without an explicit zero-archive assertion. |
| Hidden selected templates | Automated | [AllTrainingsFeatureSceneIosTest.kt](../../feature/all-trainings/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/AllTrainingsFeatureSceneIosTest.kt) `resourcesPagingBranchesSelectionAndActionsRenderAndDispatch` | The scene checks the selection count and filter control. |

## [training-editor](../specs/training-editor/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| No exercises | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `OnSaveClick with empty exercises emits ShowSaveError — reachable` | Saving a named template without exercises emits a save error. |
| Missing name | Partial | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `OnSaveClick with blank name flips nameError — reachable` | An empty name flags the field, but the fixture does not contain spaces. |
| Plan removal | Automated | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `OnExercisePlanAction removing the last set normalizes to null` | Removing the final set leaves a null card plan and an empty summary. |
| Discard | Partial | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `OnConfirmDiscard restores the positions a reorder changed` | Separate cases restore positions and plans without combining reorder and set edits in one draft. |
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
| Live workout | Partial | [PlanEditorStateRouteArgTest.kt](../../feature/plan-editor/src/commonTest/kotlin/io/github/stslex/workeeper/feature/plan_editor/ui/mvi/store/PlanEditorStateRouteArgTest.kt) `live workout entry maps to PerformedExercise mode` | The route selects performed-exercise mode without verifying that the type controls are hidden. |
| Back while confirming | Automated | [ClickHandlerTest.kt](../../feature/plan-editor/src/commonTest/kotlin/io/github/stslex/workeeper/feature/plan_editor/mvi/handler/ClickHandlerTest.kt) `OnBackClick with open dialog dismisses dialog before propagating` | Back clears the warning and pending change without dispatching navigation. |
| Discard | Automated | [ClickHandlerTest.kt](../../feature/plan-editor/src/commonTest/kotlin/io/github/stslex/workeeper/feature/plan_editor/mvi/handler/ClickHandlerTest.kt) `OnConfirmDiscard closes the sheet and navigates back without persisting` | Discard sends plain Back and records no save request. |
| Save | Automated | [NavigationResultTest.kt](../../app/app/src/androidTest/kotlin/io/github/stslex/workeeper/app/NavigationResultTest.kt) `planEditorSaveReachesTheLiveSessionThatOpenedIt` | Saving a new set returns to the live caller and changes its previously empty plan label. |

## [exercise-plans](../specs/exercise-plans/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Deliberately empty | Automated | [LiveWorkoutInteractorImplTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt) `loadSession with non-adhoc training and empty plan returns empty without adhocPlans fallback` | An explicit empty plan remains empty and the fallback lookup is never called. |
| No plan value | Automated | [LiveWorkoutInteractorImplTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt) `loadSession with non-adhoc training and null trainingExercise plan falls back to batch adhocPlans` | A null template value loads the default set with its weight, reps and type. |
| One-off | Partial | [LiveWorkoutInteractorImplTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt) `loadSession reads isPlanAttached from key presence not from plan nullability` | The missing row stays detached, but this fixture supplies no exercise default to load. |

## [live-workout](../specs/live-workout/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Missing session | Partial | [CommonHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/CommonHandlerTest.kt) `a session that is not there is abandoned the same way not shown as empty` | The missing session sets a failure flag without asserting visible feedback and exit. |
| Picker open | Partial | [ExercisePickerHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ExercisePickerHandlerTest.kt) `OnDismiss flips picker to Hidden` | Direct dismissal hides the picker without exercising Back or asserting that the workout stays open. |
| Leave | Automated | [RouteReachabilityTest.kt](../../app/app/src/androidTest/kotlin/io/github/stslex/workeeper/app/RouteReachabilityTest.kt) `liveWorkoutIsReEnteredThroughTheActiveSessionBanner` | The device test leaves a blank session and reopens it via the active-session banner. |
| Return from skip | Automated | [ClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt) `OnSkipExercise on a skipped exercise returns it to the session` | Returning a skipped exercise retains its logged set and persists the cleared skip flag. |
| Completed card | Partial | [ClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt) `OnExerciseHeaderClick toggles expansion for DONE exercises` | The done card expands and collapses, but its completion status is not rechecked. |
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
| Dismiss | Partial | [DialogClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/DialogClickHandlerTest.kt) `OnResetSetsDismiss hides the dialog` | The dialog closes without checking any previously recorded sets. |
| Confirm | Automated | [DialogClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/DialogClickHandlerTest.kt) `OnResetSetsConfirm clears performed sets and calls resetExerciseSets` | Confirmation empties the performed rows and issues one reset for that exercise. |
| Edited planned set | Automated | [LiveSetMutatorTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/LiveSetMutatorTest.kt) `applySetUnchecked restores draft from user values when the row was a modified plan set` | Checks that the recorded values take precedence over the original plan. |
| Extra set | Automated | [LiveSetMutatorTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/LiveSetMutatorTest.kt) `applySetUnchecked restores draft from user values for a set added beyond plan via Add Set` | Checks restoration at a position with no plan row. |
| Only row | Automated | [LiveSetMutatorTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/LiveSetMutatorTest.kt) `applyRemoveLastSet refuses to go below one row` | Checks the single-row guard. |
| Shorter visible list | Automated | [LiveSetMutatorTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/LiveSetMutatorTest.kt) `applyRemoveLastSet truncates below the plan without touching it` | The mutation changes visible positions independently of the stored plan. |

## [workout-completion](../specs/workout-completion/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Nothing logged | Partial | [ClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt) `OnFinishClick on an empty session opens the empty-finish dialog from the copy in one write` | The ad hoc prompt offers both actions, but the library case starts with discard already disabled. |
| Missing name | Automated | [DialogClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/DialogClickHandlerTest.kt) `OnFinishNameChange with blank text sets the required error and disables confirm` | A space-only draft sets the required error and disables confirmation. |
| Failure | Partial | [SessionRepositoryImplFinishAtomicDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplFinishAtomicDbTest.kt) `finishSessionAtomic rolls back state, name, and graduation when an inner write throws` | Rollback and failure feedback have separate tests without one failed transaction reaching the UI. |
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
| Timeout | Partial | [ClickHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt) `undo timeout commits the deferred exercise delete` | Dispatching timeout causes deletion. Verify the undo timer itself triggers this action. |
| Existing name | Partial | [ExercisePickerHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ExercisePickerHandlerTest.kt) `loadResults_exactMatchCaseInsensitive_hidesCreateCta` | The create action is hidden. Also verify the existing result stays visible. |
| New name | Automated | [ExercisePickerHandlerTest.kt](../../feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ExercisePickerHandlerTest.kt) `loadResults_partialMatch_showsCreateCta` | Checks that partial results leave creation available. |

## [session-history](../specs/session-history/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| From history | Automated | [NavigationHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/NavigationHandlerTest.kt) `OpenPastSession navigates to PastSession with the session uuid` | Checks the route and selected identifier after the Home handler forwards the tap. |
| Retry | Partial | [ClickHandlerTest.kt](../../feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/ClickHandlerTest.kt) `OnRetryLoad consumes Init` | Retry dispatches initialization. Check the subsequent read against the original session ID. |
| Multiple edits | Automated | [InputHandlerTest.kt](../../feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/InputHandlerTest.kt) `rapid valid inputs debounce to a single persist with the latest value` | Checks write count and the final edited value. |
| Invalid follow-up | Automated | [InputHandlerTest.kt](../../feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/InputHandlerTest.kt) `invalid follow-up input cancels in-flight persist` | An invalid edit suppresses the previously scheduled write. |
| Write failure | Automated | [InputHandlerTest.kt](../../feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/InputHandlerTest.kt) `persist failure reverts to the last saved set and emits SaveFailedSnackbar` | Checks the restored row and failure event. |
| Reorder | Partial | [SetRepositoryImplDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SetRepositoryImplDbTest.kt) `reorderSets rewrites position values to match supplied order in one transaction` | The repository persists positions. Verify the reordered history screen after a refresh. |
| Dismiss deletion | Partial | [PastSessionFeatureSceneIosTest.kt](../../feature/past-session/src/iosTest/kotlin/io/github/stslex/workeeper/feature/past_session/PastSessionFeatureSceneIosTest.kt) `resourcesTotalsPhasesSheetDialogsAndActionsRenderAndDispatch` | The scene emits dismissal. Verify that cancelling leaves the session in storage. |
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
| See all | Partial | [ClickHandlerTest.kt](../../feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt) `OnPickerSeeAllClick hides picker and consumes OpenAllTrainings` | The navigation command is asserted. Verify the picker is also hidden. |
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
| Reopen | Partial | [SettingsInteractorImplTest.kt](../../feature/settings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/settings/domain/SettingsInteractorImplTest.kt) `observeStartCardMode maps stored string to the domain mode` | Stored values round-trip through mappings. Recreate Settings against a persisted choice. |
| Obsolete preference | Automated | [SettingsInteractorImplTest.kt](../../feature/settings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/settings/domain/SettingsInteractorImplTest.kt) `observeStartCardMode returns WEEK for unknown stored value` | The unknown encoding maps to the weekly mode. |
| Open archive | Automated | [SettingsNavigationHandlerTest.kt](../../feature/settings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/SettingsNavigationHandlerTest.kt) `OpenArchive navigates to Screen Archive` | Checks the Archive route forwarded by the click handler. |
| External information | Partial | [SettingsClickHandlerTest.kt](../../feature/settings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/SettingsClickHandlerTest.kt) `OnLicenseClick emits Haptic ContextClick then ShowExternalLink license url` | The URL event is checked. Verify delivery through the platform opener. |
| Unavailable provider | Automated | [SettingsUnavailableBackupTest.kt](../../feature/settings/src/iosTest/kotlin/io/github/stslex/workeeper/feature/settings/SettingsUnavailableBackupTest.kt) `allBackupActionsLeaveStateAndEventsUnchanged` | The unavailable handler processes the backup actions without UI effects. |

## [archive](../specs/archive/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Linked exercise | Partial | [AllExercisesInteractorImplTest.kt](../../feature/all-exercises/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/domain/AllExercisesInteractorImplTest.kt) `archiveExercise returns Blocked when active trainings exist` | Checks the blocking result. Verify the persisted active flag together with the displayed reason. |
| Restore item | Partial | [TrainingRepositoryImplDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/training/TrainingRepositoryImplDbTest.kt) `archive flips archived and writes archivedAt and restore reverses` | Checks restoration in storage. Verify the snackbar and its target after the list refresh. |
| Undo | Partial | [ArchiveClickHandlerTest.kt](../../feature/archive/src/commonTest/kotlin/io/github/stslex/workeeper/feature/archive/mvi/handler/ArchiveClickHandlerTest.kt) `OnUndoRestore emits ContextClick haptic` | The test asserts haptics. Verify re-archival by reading the item after undo. |

## [permanent-deletion](../specs/permanent-deletion/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Reconsider | Partial | [ExerciseDeferredDeleteDbTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ExerciseDeferredDeleteDbTest.kt) `undo — or a process death inside the window — leaves the row` | A fake row set survives when the commit is skipped. Exercise undo explicitly and check the database. |
| Protected exercise | Partial | [ExerciseRepositoryImplDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/exercise/ExerciseRepositoryImplDbTest.kt) `canBulkPermanentDelete returns false for empty input and reflects per-uuid checks` | History blocks the bulk check. Assert the detail menu against an exercise with finished sessions. |
| Confirm deletion | Partial | [ClickHandlerTest.kt](../../feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt) `permanent delete replaces the menu with its confirm in one write` | Checks the confirmation prompt. Verify immediate deletion after acceptance. |
| Dismiss | Partial | [ArchiveClickHandlerTest.kt](../../feature/archive/src/commonTest/kotlin/io/github/stslex/workeeper/feature/archive/mvi/handler/ArchiveClickHandlerTest.kt) `OnDeleteDismiss clears pending delete state` | The warning closes. Check that the row remains archived. |
| Confirm | Partial | [ArchiveClickHandlerTest.kt](../../feature/archive/src/commonTest/kotlin/io/github/stslex/workeeper/feature/archive/mvi/handler/ArchiveClickHandlerTest.kt) `OnDeleteConfirm emits LongPress haptic and clears target` | Checks target clearing. Verify removal from persistent storage and the archive list. |

## [navigation](../specs/navigation/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Repeat tap | Partial | [NavigatorEventBusTest.kt](../../app/common/src/androidHostTest/kotlin/io/github/stslex/workeeper/navigation/NavigatorEventBusTest.kt) `navTo emits NavTo command for bottom-bar singleTop screens` | The bus emits the right command. Check stack size after two taps at the UI bridge. |
| Root back | Automated | [AppRootIosTest.kt](../../app/common/src/iosTest/kotlin/io/github/stslex/workeeper/AppRootIosTest.kt) `rootBackFallsThroughToThePlatformAndLeavesHomeMounted` | The shared host consumes child back. At Home the dispatcher fallback runs once and Home stays visible. |
| Return from a saved plan | Partial | [NavigationResultContractTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/NavigationResultContractTest.kt) `each produced result is delivered exactly once per cycle` | Channel consumption is covered. Recompose the actual plan caller and count reloads. |
| No result | Partial | [NavigationResultContractTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/NavigationResultContractTest.kt) `a destination that has produced nothing reads as null` | Absence is typed. Leave a dirty plan without saving and verify no reload occurs. |
| Abandoned result | Automated | [NavigatorEventBusTest.kt](../../app/common/src/androidHostTest/kotlin/io/github/stslex/workeeper/navigation/NavigatorEventBusTest.kt) `plain popBack clears a pending result` | Exercises the plain pop command with a populated channel. |
| Independent destinations | Automated | [NavigatorEventBusTest.kt](../../app/common/src/androidHostTest/kotlin/io/github/stslex/workeeper/navigation/NavigatorEventBusTest.kt) `popBackWithResult does not clear other pending channels` | Checks preservation of the other channel. |

## [app-dialogs](../specs/app-dialogs/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Competing messages | Automated | [AppDialogResolverTest.kt](../../feature/app-dialogs/impl/src/commonTest/kotlin/io/github/stslex/workeeper/feature/app_dialogs/impl/domain/AppDialogResolverTest.kt) `RestoreFailure outranks every other variant when all flags are set` | The resolver chooses failure among all pending variants. |
| Delayed dismissal | Automated | [AppDialogRepositoryTest.kt](../../feature/app-dialogs/impl/src/commonTest/kotlin/io/github/stslex/workeeper/feature/app_dialogs/impl/data/AppDialogRepositoryTest.kt) `new terminal owner replaces identical payload and stale dismiss preserves it` | The newer notice survives dismissal by its predecessor. |
| Process restart | Partial | [ReplacementRowsTests.swift](../../iosApp/WorkeeperUITests/ReplacementRowsTests.swift) `testNormalLaunchRecoversExactTrainingAndExercise` | Recovery checks a terminal notice on launch. Kill the app before acknowledging an already visible notice and relaunch. |
| Unrecognized reason | Automated | [AppDialogResolverTest.kt](../../feature/app-dialogs/impl/src/commonTest/kotlin/io/github/stslex/workeeper/feature/app_dialogs/impl/domain/AppDialogResolverTest.kt) `RestoreFailure with unparseable reason name falls back to Unknown` | Checks fallback for an unrecognized enum value. |

## [user-feedback](../specs/user-feedback/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Language change | Automated | [ComposeStringResolverTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/strings/ComposeStringResolverTest.kt) `resolvesTheRussianCatalog` | Checks the localized catalog through the Android resolver. |
| Long press | Automated | [ClickHandlerTest.kt](../../feature/all-exercises/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/mvi/handler/ClickHandlerTest.kt) `long press inside selection fires ContextClick not a second LongPress` | The selection tests distinguish initial long press from toggling a further item. |
| Undo action | Partial | [SnackbarOutcomeTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/snackbar/SnackbarOutcomeTest.kt) `ActionPerformed fires the action and never the commit` | The action runs instead of the commit. Verify the undo callback acts on the intended item. |
| Corrected field | Partial | [AccessibilitySemanticsTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/components/AccessibilitySemanticsTest.kt) `accessibilityPropertiesTheRebuildsCouldDrop` | Static label and error semantics are checked. Correct the same field and verify the transition. |
| List boundary | Automated | [AccessibilitySemanticsTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/components/AccessibilitySemanticsTest.kt) `accessibilityPropertiesTheRebuildsCouldDrop` | First-row semantics contain Move down and omit Move up. |
| Timeout without a choice | Automated | [SnackbarOutcomeTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/snackbar/SnackbarOutcomeTest.kt) `a timed-out show — null — is a dismissal, and commits` | Checks timeout dispatch independently of an explicit dismissal. |
