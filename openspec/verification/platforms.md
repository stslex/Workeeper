# Platform services

[How to read the evidence](README.md) · [Contract index](../coverage.md)

## [android-host](../specs/android-host/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Both decisions | Automated | [MainActivityRecoveryTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/MainActivityRecoveryTest.kt) `interruptedRestoreWinsWhenMigrationAlsoRequiresRecovery` | Robolectric creates MainActivity with both decisions and checks the target activity, interrupted-restore scenario, Continue bit and finishing state. |
| Startup migration | Automated | [RecoveryActivityModelTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/RecoveryActivityModelTest.kt) `StartupMigration never runs the Continue checker` | The migration route keeps Continue hidden even with opt-in and performs no check. |
| Failed check | Automated | [RecoveryActivityModelTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/RecoveryActivityModelTest.kt) `integrity failure never reaches confirmation or abandonment` | The failed check leaves recovery visible and never requests restart. |
| No camera | Automated | [AndroidApks.kt](../../lint-rules/project-checks/src/main/kotlin/AndroidApks.kt) `fun checkManifest` | Both phone debug APKs explicitly mark camera hardware optional and require no other camera feature. |
| System transfer | Automated | [RecoveryBackupRulesTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/app/RecoveryBackupRulesTest.kt) `restore protocol DataStore is excluded from legacy cloud and device transfer` | The parser checks the exact exclusion in legacy, cloud and transfer rules. |
| Changed recovery owner | Automated | [RecoveryActivityModelTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/RecoveryActivityModelTest.kt) `confirmation cannot abandon a replacement owner` | Changes ownership between the check and confirmation. |

## [ios-host](../specs/ios-host/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Successful launch | Automated | [TrainingPersistenceTests.swift](../../iosApp/WorkeeperUITests/TrainingPersistenceTests.swift) `testTemplateSurvivesProcessRelaunch` | The installed app returns to shared Home and shows the saved template exactly once after relaunch. |
| Unavailable database | Automated | [TrainingPersistenceTests.swift](../../iosApp/WorkeeperUITests/TrainingPersistenceTests.swift) `testStartupOpensExpectedSurface` | Recovery exposes Retry and a controlled failure without displaying the shared Home graph. |
| Camera denied | Automated | [TrainingPersistenceTests.swift](../../iosApp/WorkeeperUITests/TrainingPersistenceTests.swift) `testDeniedCameraCanOpenAppSettings` | The denied-camera action brings the system Settings app to the foreground. |
| Picked image | Automated | [TrainingPersistenceTests.swift](../../iosApp/WorkeeperUITests/TrainingPersistenceTests.swift) `testPickedImageSurvivesRelaunchInPreviewAndViewer` | The selected image is checked in the preview and full-size viewer after process relaunch. |
| Privacy policy | Automated | [IosAppGraphTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraphTest.kt) `settingsPersistTheChoiceAndForwardBothExternalLinks` | The mounted iOS Settings screen sends the policy URL to the recording platform handler. The installed test separately checks Safari. |

## [ios-installation](../specs/ios-installation/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Concurrent readers | Automated | [IosInstallEpochSourceTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosInstallEpochSourceTest.kt) `independentCallersConvergeOnFirstUse` | Concurrent clients and the published file agree on a single installation identity. |
| Damaged file | Automated | [IosInstallEpochSourceTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosInstallEpochSourceTest.kt) `invalidStorageIsPreserved` | Malformed bytes survive failed reads and a companion test rejects orphan candidates. |
| Transferred state | Automated | [IosInstallEpochSourceTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosInstallEpochSourceTest.kt) `foreignEpochClearsOnlyRestoreDialogs` | Foreign restore dialogs are cleared and the preflight suite separately verifies journal removal without applying its rows. |

## [ios-replacement](../specs/ios-replacement/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Late write | Automated | [IosReplacementPreflightTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosReplacementPreflightTest.kt) `preparedAfterRenameRestoresLateOriginal` | Compensation restores the original training including its late write. |
| Insufficient storage | Automated | [IosReplacementPreflightTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosReplacementPreflightTest.kt) `failedCapacityQueryNeverPublishesUndoOrClaimsTheJournal` | A failing capacity lookup leaves the attempt absent and publishes no undo. |
| Successful switch | Automated | [ReplacementRowsTests.swift](../../iosApp/WorkeeperUITests/ReplacementRowsTests.swift) `testWarmSwapShowsOnlyIncomingRows` | The running app displays the incoming training and exercise without prior rows after the switch. |
| Interrupted rename | Automated | [IosReplacementPreflightTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosReplacementPreflightTest.kt) `preparedAfterRenameRestoresLateOriginal` | Reconciliation after an uncommitted rename restores the exact original pre-image. |
| Missing undo | Automated | [IosReplacementPreflightTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosReplacementPreflightTest.kt) `preparedMissingUndoPreservesEvidenceAndRefusesPriorPointer` | The attempt and prior pointer remain intact without a substituted swap or terminal notice. |
| Transient failure | Automated | [IosReplacementPreflightTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosReplacementPreflightTest.kt) `transientLiveRoomOpenFailureKeepsCommittedForRetry` | Open failure preserves the committed state and a later attempt verifies the incoming rows. |
| Invalid candidate | Automated | [IosReplacementPreflightTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosReplacementPreflightTest.kt) `committedIncompleteLiveSchemaCompensatesFromExactUndo` | Schema rejection restores the late original and leaves the unrelated undo digest unchanged. |
| Verified commit | Automated | [IosReplacementPreflightTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosReplacementPreflightTest.kt) `committedMissingUndoClearsUnrelatedPriorPointer` | Incoming data survives with no undo pointer and the success notice reports no previous version. |
| Pending delivery | Automated | [IosRuntimeTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosRuntimeTest.kt) `failedTerminalWriteSealsWorkAndRetryDeliversTheOriginalOwner` | Retry replays the same terminal for the original owner while incoming rows survive and admission reopens. |
| Committed rollback | Automated | [IosReplacementPreflightTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosReplacementPreflightTest.kt) `committedCompensationFinalizesWithoutConsumedSource` | Reconciliation completes the committed compensation after source removal and retains the prior pointer. |
| Delayed choice | Automated | [IosRuntimeTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosRuntimeTest.kt) `supersededUndoDelayedChoiceLeavesNewerUndoUsable` | Exercises selection of the successor after a stale choice. |
| Capacity changes during validation | Automated | [IosRuntimeTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosRuntimeTest.kt) `confirmUndoRechecksCapacityAfterValidationCopy` | Checks the second capacity check after validation. |

## [wear-controller](../specs/wear-controller/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| No reachable phone | Automated | [WatchTransportCoordinatorTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportCoordinatorTest.kt) `from Loading, no reachable phone shows the retry surface and Retry refreshes` | No reachable node exposes a retry that requests another refresh. |
| Read-only display | Automated | [WatchWorkoutReducerCacheRestoreTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/state/WatchWorkoutReducerCacheRestoreTest.kt) `restoredGrantIsStrippedAndCannotIssueACommand` | Restored data cannot issue a command even if cached with a grant. |
| Weightless exercise | Automated | [WearControllerScreenTest.kt](../../app/wear/src/androidTest/kotlin/io/github/stslex/workeeper/wear/ui/WearControllerScreenTest.kt) `weightlessPayloadAndCompletionNeverExposeWrongControls` | The weight card is absent for the weightless fixture. |
| Submit | Automated | [WatchRuntimeOwnerTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/runtime/WatchRuntimeOwnerTest.kt) `completionIssuesFingerprintAndInFlightWithoutInventingAcknowledgement` | Checks the edited weight in the outgoing command and disables repeat submission until a reply. |
| Phone completed the selected set | Automated | [WatchSelectionRulesTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/runtime/WatchSelectionRulesTest.kt) `rule 4, a set the phone completed, moves to the first incomplete set of the same exercise` | Reconciliation remains on the same exercise. |
| Exercise no longer eligible | Automated | [WatchSelectionRulesTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/runtime/WatchSelectionRulesTest.kt) `rule 2, a selected exercise gone, skipped or finished, selects rule R` | All three conditions fall back to default selection. |
| New source | Automated | [WatchRuntimeOwnerTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/runtime/WatchRuntimeOwnerTest.kt) `compatibleHandshakePreservesDraftButSourceChangeClearsIt` | Compares compatible and incompatible updates. |
| Unsaved weight | Automated | [WatchRuntimeOwnerTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/runtime/WatchRuntimeOwnerTest.kt) `draftsAreMemoryOnlyAndExplicitNullWeightIsPreserved` | Compares visible and stored weight. |

## [wear-surfaces](../specs/wear-surfaces/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Rapid redraw | Automated | [WatchTransportCoordinatorTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportCoordinatorTest.kt) `a Tile render refreshes only when no handshake completed within the minimum age` | Virtual time exercises the instant before and at the refresh boundary. |
| Clock change | Automated | [WearAmbientControllerTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/ambient/WearAmbientControllerTest.kt) `wall clock changes cannot supply or extend the monotonic authority deadline` | Moving wall time cannot prolong interaction rights. |
| Expiry check fails | Automated | [WearAmbientControllerTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/ambient/WearAmbientControllerTest.kt) `failed expiry check never exposes an interactive state` | The failed check cannot publish an interactive controller. |
| Denied permission | Automated | [WearOngoingNoticeTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/ui/WearOngoingNoticeTest.kt) `deniedNotificationKeepsControllerUsableAndRequiresExplicitEnableAction` | Checks explicit enable requests, completion availability and ordinary editing. |

## [wear-protocol](../specs/wear-protocol/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Oversized outline | Automated | [PhoneWorkoutBridgeImplTest.kt](../../feature/wear-bridge/src/test/kotlin/io/github/stslex/workeeper/feature/wear_bridge/PhoneWorkoutBridgeImplTest.kt) `a session that grows past the budget gets PayloadTooLarge on every path and no path throws` | A real oversized session loses its actionable outline across response paths. |
| No sets | Automated | [PhoneWorkoutBridgeImplTest.kt](../../feature/wear-bridge/src/test/kotlin/io/github/stslex/workeeper/feature/wear_bridge/PhoneWorkoutBridgeImplTest.kt) `empty first exercise returns NoSetRows and never skips to a later valid target` | The first set-less exercise prevents selection of a later set. |
| Progress | Automated | [OutlineRulesTest.kt](../../core/wear-protocol/src/test/kotlin/io/github/stslex/workeeper/core/wear/protocol/OutlineRulesTest.kt) `exercise progress counts finished exercises out of the ones that are not skipped` | Checks progress against mixed exercise states. |
| Out of bounds | Automated | [CommandValidationTest.kt](../../core/wear-protocol/src/test/kotlin/io/github/stslex/workeeper/core/wear/protocol/CommandValidationTest.kt) `reps boundaries use exact typed outcomes` | The phone validator rejects 1,000 repetitions. |
| Invalid weight | Automated | [CommandValidationTest.kt](../../core/wear-protocol/src/test/kotlin/io/github/stslex/workeeper/core/wear/protocol/CommandValidationTest.kt) `weightless command rejects every non-null weight including zero` | The boundary distinguishes explicit null from numeric zero. |
| Missing key | Automated | [WearProtocolCodecTest.kt](../../core/wear-protocol/src/test/kotlin/io/github/stslex/workeeper/core/wear/protocol/WearProtocolCodecTest.kt) `complete routing turns only numeric token corruption into correlated rejection` | Removes the weight key from the encoded command, verifies absence and checks the correlated numeric rejection and command ID. |
| Skip change | Automated | [PhoneWorkoutBridgeImplTest.kt](../../feature/wear-bridge/src/test/kotlin/io/github/stslex/workeeper/feature/wear_bridge/PhoneWorkoutBridgeImplTest.kt) `skipping a skipped exercise and returning one that is not skipped are TargetChanged` | No-op requests fail in both directions. |

## [wear-mutations](../specs/wear-mutations/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Identical replay | Automated | [PhoneWorkoutBridgeImplTest.kt](../../feature/wear-bridge/src/test/kotlin/io/github/stslex/workeeper/feature/wear_bridge/PhoneWorkoutBridgeImplTest.kt) `applied command commits one row one receipt and exact replay is idempotent` | Counts stored sets and receipts after an identical retry. |
| Changed payload | Automated | [PhoneWorkoutBridgeImplTest.kt](../../feature/wear-bridge/src/test/kotlin/io/github/stslex/workeeper/feature/wear_bridge/PhoneWorkoutBridgeImplTest.kt) `reused correlation with changed command body is rejected instead of replaying success` | The same correlation cannot replay a success after the body changes. |
| Expiry | Automated | [PhoneWorkoutBridgeImplTest.kt](../../feature/wear-bridge/src/test/kotlin/io/github/stslex/workeeper/feature/wear_bridge/PhoneWorkoutBridgeImplTest.kt) `lease admits at 119999ms and rejects at the exact 120000ms boundary` | Exercises both sides of the phone lease boundary. |
| Replay after expiry | Automated | [PhoneWorkoutBridgeImplTest.kt](../../feature/wear-bridge/src/test/kotlin/io/github/stslex/workeeper/feature/wear_bridge/PhoneWorkoutBridgeImplTest.kt) `exact durable receipt remains idempotent after the original lease expires` | Checks the durable receipt after the original lease expires. |

## [wear-sync](../specs/wear-sync/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Concurrent refresh | Automated | [WatchTransportCoordinatorTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportCoordinatorTest.kt) `a refresh requested during a command gets its token only after the command` | Refresh issuance waits for command settlement. |
| Wrong correlation | Automated | [WatchTransportCoordinatorTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportCoordinatorTest.kt) `a response for another correlation is no response` | The outstanding request cannot consume the mismatched response. |
| User retry | Automated | [WatchTransportCoordinatorTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportCoordinatorTest.kt) `a timed out command retries once with the same command id and then abandons` | The retry keeps command identity and changes correlation. |
| Repeated timeout | Automated | [WatchTransportCoordinatorTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportCoordinatorTest.kt) `a timed out command retries once with the same command id and then abandons` | A second timeout abandons the command and adds one refresh. |
| Decode failure | Automated | [WatchTransportCoordinatorTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportCoordinatorTest.kt) `an undecodable command response closes the command and stops the ongoing surface` | The malformed reply terminates the command without a follow-up handshake. |
| Signal delivery | Automated | [WatchTransportPhoneChangeTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportPhoneChangeTest.kt) `an O6 while interactive and idle starts one handshake` | While the handshake is held, the signal retires authority, preserves display data and sends no set command. A new snapshot restores authority. |
| Budget spent | Automated | [WatchTransportCoordinatorTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportCoordinatorTest.kt) `automatic handshakes stop at the budget and user refreshes are not limited` | Exercises the automatic limit and an explicit request. |
| Change burst | Automated | [WatchTransportPhoneChangeTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportPhoneChangeTest.kt) `the bucket starts ten O6 handshakes at once and the eleventh one refill period after the first` | Exercises deferral until the first refill. |
| Two paired watches | Automated | [PhoneChangeNotifierTest.kt](../../feature/wear-bridge/src/test/kotlin/io/github/stslex/workeeper/feature/wear_bridge/transport/PhoneChangeNotifierTest.kt) `an applied watch command signals a second watch that holds an older state` | Checks the recipient list against known revisions. |

## [wear-cache](../specs/wear-cache/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Restart | Automated | [WatchSnapshotCacheTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/cache/WatchSnapshotCacheTest.kt) `same-boot process restart exposes canonical snapshot as display-only` | The persisted display returns without authority. |
| Boundary | Automated | [WatchSnapshotCacheTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/cache/WatchSnapshotCacheTest.kt) `TTL boundary deletes before protocol decode and deletion failure never exposes payload` | Expiry with failed deletion and boot mismatch both prevent payload decoding in this suite. |
| No session | Automated | [WatchSnapshotCacheTest.kt](../../app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/cache/WatchSnapshotCacheTest.kt) `no-session tombstone replaces active bytes before publication` | The stored marker supersedes the active payload before publication. |
