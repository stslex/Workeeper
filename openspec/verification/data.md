# Data and runtime

[How to read the evidence](README.md) · [Contract index](../coverage.md)

## [workout-data](../specs/workout-data/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Remove a session | Automated | [SessionRepositoryImplWriteDbTest.kt](../../core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplWriteDbTest.kt) `deleteSession removes the row and cascades performed_exercise plus sets` | The write test checks all three levels after session deletion. |
| Remove a training row | Automated | [SessionDaoPagedRecentWithStatsTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/session/SessionDaoPagedRecentWithStatsTest.kt) `deletingATrainingCascadesToItsSessions` | Deleting one training removes its session and preserves the unrelated session. |
| Reuse an archived name | Automated | [ExerciseDaoTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/exercise/ExerciseDaoTest.kt) `archiving does not release a case insensitive exercise name` | A differently cased insert fails after archival. Only the original archived exercise remains. |
| Referenced exercise | Automated | [SetDaoTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/session/SetDaoTest.kt) `a performed reference prevents direct exercise deletion` | The direct delete raises a constraint violation and leaves the exercise and performed row intact. |
| Duplicate addition | Automated | [TrainingExerciseDaoTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/training/TrainingExerciseDaoTest.kt) `a different position cannot add the same exercise to a training twice` | Room refuses the second association and returns only the original row. |
| Duplicate target | Automated | [SetDaoTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/session/SetDaoTest.kt) `a second insert at the same set position replaces the previous row` | The DAO receives two distinct set IDs for one position. A single row with the replacement weight remains. |

## [database-migrations](../specs/database-migrations/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Old supported version | Automated | [IosAppDatabaseTest.kt](../../core/data/database/src/iosTest/kotlin/io/github/stslex/workeeper/core/data/database/IosAppDatabaseTest.kt) `upgradesV5ThroughV7` | A version 5 database upgrades to the current identity with its historical rows preserved. |
| No path | Automated | [BackupInteractorImplTest.kt](../../feature/settings/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/settings/domain/BackupInteractorImplTest.kt) `restoreLatest with no migration path returns MissingMigrationPath` | Version 4 is refused before download or replacement and the adjacent BackupTooNew test covers newer input. |
| Historical quick start | Automated | [AppDatabaseMigrationTest.kt](../../core/data/database/src/androidDeviceTest/kotlin/io/github/stslex/workeeper/core/data/database/AppDatabaseMigrationTest.kt) `migrate5to6_deletesOrphanAdhocTrainingRow` | The orphan test and its companion with a live session check both sides of the migration. |
| Duplicate positions | Automated | [AppDatabaseMigrationTest.kt](../../core/data/database/src/androidDeviceTest/kotlin/io/github/stslex/workeeper/core/data/database/AppDatabaseMigrationTest.kt) `migrate6to7_reconcilesDuplicateTargetsWithoutLosingRows` | The migrated rows retain all original identifiers at distinct positions. |
| Clean input | Automated | [Migration7ReconciliationTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/migration/Migration7ReconciliationTest.kt) `a database with no duplicate reconciles nothing and reports nothing` | Clean input leaves zero moves and no pending report. |
| Sparse positions | Automated | [AppDatabaseMigrationTest.kt](../../core/data/database/src/androidDeviceTest/kotlin/io/github/stslex/workeeper/core/data/database/AppDatabaseMigrationTest.kt) `migrate6to7_reconcilesEachPerformedExerciseAgainstItsOwnSparseMaximum` | Checks two independently numbered groups. |

## [preferences](../specs/preferences/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| First read | Automated | [CommonDataStorePersistenceTest.kt](../../core/data/dataStore/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/dataStore/store/CommonDataStorePersistenceTest.kt) `an absent key reads as the WEEK default on first launch` | An empty file yields SYSTEM, WEEK and two absent date bounds. |
| Restart | Automated | [CommonDataStorePersistenceTest.kt](../../core/data/dataStore/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/dataStore/store/CommonDataStorePersistenceTest.kt) `the start card mode survives process death` | A fresh DataStore generation reads back both the start mode and the later theme change. |
| Single bound | Automated | [CommonDataStorePersistenceTest.kt](../../core/data/dataStore/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/dataStore/store/CommonDataStorePersistenceTest.kt) `an end date alone leaves the start date absent after reopening` | A fresh generation reads the saved end date and a null start date. |

## [application-runtime](../specs/application-runtime/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Unresolved recovery | Automated | [StartupProcessorTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/StartupProcessorTest.kt) `suspend preflight - RecoveryRequired routes to recovery and arms ZERO db-bound work` | An unresolved restore routes to recovery with database work suppressed. |
| Healthy launch | Automated | [StartupProcessorTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/StartupProcessorTest.kt) `an ordinary launch never seals worker admission` | Healthy startup returns Proceed and leaves worker admission open. |
| Late callback | Automated | [IosRuntimeTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosRuntimeTest.kt) `finalizedCandidateRetriesPublicationWithoutAnotherSwap` | A delayed acknowledgement from the prior generation leaves the successor dialog intact. |
| Still in use | Automated | [AppRuntimeReplacementTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/AppRuntimeReplacementTest.kt) `unreleased lease aborts pre-PONR - rejection, admission reopens, retry works` | A held lease prevents close or swap and releasing it permits a later attempt. |

## [database-replacement](../specs/database-replacement/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Insufficient capacity | Automated | [AppRuntimeReplacementTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/AppRuntimeReplacementTest.kt) `capacity rejection creates no undo journal close or swap and keeps generation serving` | The refusal leaves the original generation serving without irreversible effects. |
| Nested transaction | Automated | [AppRuntimeReplacementTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/AppRuntimeReplacementTest.kt) `a restore submitted from inside a transaction is rejected, never deadlocked` | A nested restore returns rejection without executing a swap. |
| Uncertain claim | Automated | [AppRuntimeReplacementTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/AppRuntimeReplacementTest.kt) `restart policy treats an ambiguous journal claim failure as PONR` | A second replacement is refused with no callbacks. Both owned files retain their bytes and only one restart is requested. |
| Restart policy | Automated | [AppRuntimeReplacementTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/AppRuntimeReplacementTest.kt) `private fun verifyRestartDrain` | Holds UI, backup and Wear access across replacement. Close precedes swap after release and restart runs once. BackupClickHandlerTest excludes another Settings restart. |
| Rollback request | Automated | [AppRuntimeReplacementTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/AppRuntimeReplacementTest.kt) `an exact rollback applies A while unrelated active P survives` | Checks the applied undo reference and zero undo creations while preserving an unrelated previous undo. |
| Caller cancellation | Automated | [AppRuntimeReplacementTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/AppRuntimeReplacementTest.kt) `cancelled caller deleting its temp path cannot strand the transaction - it commits` | The requesting scope is cancelled and its file removed during replacement. |

## [drive-auth](../specs/drive-auth/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Partial grant | Automated | [DriveBackupAuthTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/auth/DriveBackupAuthTest.kt) `signIn returns PartialGrant when grantedScopes excludes drive_appdata` | A partial grant saves neither account nor token and clears the partial token. |
| Only app data | Automated | [DriveBackupAuthTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/auth/DriveBackupAuthTest.kt) `signIn returns Success when only drive_appdata granted (userinfo soft-required)` | App-data scope alone permits a successful sign-in with a fallback account. |
| Consent required | Automated | [BackupClickHandlerTest.kt](../../feature/settings/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/BackupClickHandlerTest.kt) `SignIn NeedsResolution emits AuthResolutionRequested with same intentSender` | Settings forwards the original consent request to the Android host event stream. |
| Persistent rejection | Automated | [DriveBackupStorageTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveBackupStorageTest.kt) `uploadBackup second 401 propagates as AuthRevoked` | Two attempts and one token invalidation precede the revoked error. |
| Offline sign-out | Automated | [DriveBackupAuthTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/auth/DriveBackupAuthTest.kt) `signOut clears local store even when revokeAccess fails` | A failed remote revocation still clears the local token and account. |
| Identity omitted | Automated | [DriveBackupAuthTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/auth/DriveBackupAuthTest.kt) `requestDriveFileAccess preserves existing account when grant carries no fresh identity` | Checks account identity after the incremental grant. |
| Token omitted | Automated | [DriveBackupAuthTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/auth/DriveBackupAuthTest.kt) `requestDriveFileAccess clears stale cached token when drive_file granted with no fresh token` | Prevents reuse of a token from before the grant. |

## [drive-backup](../specs/drive-backup/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Malformed metadata | Automated | [DriveBackupStorageTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveBackupStorageTest.kt) `listBackups omits missing and malformed manifests while retaining valid backups` | The listing keeps both valid entries in order and skips missing properties and a missing app version. |
| Long model | Automated | [ManifestPropertiesMapperTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/manifest/ManifestPropertiesMapperTest.kt) `toAppProperties truncates deviceModel longer than 100 chars` | The serialized model is the original prefix at the metadata limit. |
| List | Automated | [DriveBackupStorageTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveBackupStorageTest.kt) `listBackups returns refs sorted newest-first by createdAtEpochMs` | The storage suite checks newest-first order and separately asserts the app-data prefix and trash filter. |
| Missing bytes | Automated | [DriveBackupStorageTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveBackupStorageTest.kt) `downloadBackup with size mismatch returns CorruptedBackup` | The download returns corruption for a payload outside the allowed size tolerance. |
| Fourth upload | Automated | [DriveBackupStorageTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveBackupStorageTest.kt) `uploadBackup with 3 existing + new rotates oldest` | Only the oldest of four files receives a delete request. |
| Listing failure | Automated | [DriveBackupStorageTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveBackupStorageTest.kt) `uploadBackup rotation list failure does not fail upload` | A failed cleanup listing still returns the uploaded file identifier. |

## [automatic-backup](../specs/automatic-backup/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Weekly with mobile enabled | Automated | [BackupSchedulerTest.kt](../../core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/scheduler/BackupSchedulerTest.kt) `schedulePeriodic Weekly with allowOnMobileData uses CONNECTED network` | WorkManager reports CONNECTED and a seven-day repeat interval on the same periodic request. |
| Manual only | Automated | [BackupSchedulerTest.kt](../../core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/scheduler/BackupSchedulerTest.kt) `schedulePeriodic ManualOnly cancels existing periodic work` | The scheduler suite checks periodic cancellation and separately checks one-time work stays untouched. |
| Returning user | Automated | [BackupClickHandlerTest.kt](../../feature/settings/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/BackupClickHandlerTest.kt) `returningManualOnlyUserKeepsAutomaticWorkDisabled` | The returning user becomes authenticated, retains manual mode and schedules neither periodic nor immediate work. |
| Repeated enqueue | Automated | [BackupSchedulerTest.kt](../../core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/scheduler/BackupSchedulerTest.kt) `enqueueOneTime KEEP policy dedupes rapid double-taps` | A second request while work is enqueued keeps exactly one pending job with its original ID. |
| Refused lease | Automated | [BackupWorkerTest.kt](../../core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/BackupWorkerTest.kt) `a sealed admission refuses BEFORE any bookkeeping or upload` | Worker failure occurs with zero attempt writes, captures or uploads. |
| Revoked authorization | Automated | [BackupWorkerTest.kt](../../core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/BackupWorkerTest.kt) `AuthRevoked cancels periodic shows notification sets error and returns failure` | The failure cancels periodic work and requests the paused notification. |
| Network failure | Automated | [BackupWorkerTest.kt](../../core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/BackupWorkerTest.kt) `NetworkUnavailable sets error code and returns retry` | The recorded network error produces a retry without cancelling periodic work. |
| Quota or signed out | Automated | [BackupWorkerTest.kt](../../core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/BackupWorkerTest.kt) `signedOutAndQuotaFailuresAreTerminal` | Both failures record their matching error and return terminal failure. |
| Successful retry | Automated | [BackupWorkerTest.kt](../../core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/BackupWorkerTest.kt) `success path writes lastSuccess null error and cancels paused notification` | The worker records success and explicitly clears the prior error and paused notification. |
| Scheduled but idle | Automated | [BackupWorkerTest.kt](../../core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/BackupWorkerTest.kt) `a worker constructed but never started acquires NO lease` | Checks admission count immediately after construction. |
| Unexpected failure | Automated | [BackupWorkerTest.kt](../../core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/BackupWorkerTest.kt) `admission lease released even when the work body throws` | Checks release after an exceptional exit. |

## [drive-export](../specs/drive-export/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Missing grant | Automated | [SnapshotExportRunnerImplTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/SnapshotExportRunnerImplTest.kt) `no-op when drive_file is not granted` | An enabled toggle without the grant results in no export or upload. |
| Background backup | Automated | [BackupWorkerTest.kt](../../core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/BackupWorkerTest.kt) `binaryFailureAwaitsExportAndRetainsRetryWhenExportThrows` | The worker keeps its lease while export is suspended. Export failure preserves the binary retry result and releases the lease once. |
| Empty database | Automated | [DatabaseJsonExporterImplTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/export/DatabaseJsonExporterImplTest.kt) `empty database exports a valid envelope with empty arrays` | The decoded version 1 document has empty exercise and training collections. |
| Local attachment | Automated | [DatabaseJsonExporterImplTest.kt](../../core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/export/DatabaseJsonExporterImplTest.kt) `export produces full nested graph including adhoc and archived rows` | The raw JSON excludes both the image path field and the seeded local filename. |
| Missing folder | Automated | [DriveSnapshotStorageTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveSnapshotStorageTest.kt) `recreates the folder and retries once when the cached id 404s` | A stale folder response clears the cache and the upload succeeds against a newly created folder. |
| Disable | Automated | [BackupClickHandlerTest.kt](../../feature/settings/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/BackupClickHandlerTest.kt) `ToggleAiExport off persists disabled then deletes exported snapshots` | The handler verifies preference persistence before cleanup in call order. |
| Repeated enable | Automated | [BackupClickHandlerTest.kt](../../feature/settings/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/BackupClickHandlerTest.kt) `ToggleAiExport ignores a re-entrant enable while a grant is already in flight` | A second action leaves the grant request count unchanged. |
| Access declined | Automated | [BackupClickHandlerTest.kt](../../feature/settings/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/BackupClickHandlerTest.kt) `ToggleAiExport grant declined shows access-needed snackbar and stays off` | Checks that no enable write occurs and access-needed feedback is emitted. |
| No export folder | Automated | [DriveSnapshotStorageTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveSnapshotStorageTest.kt) `deleteAllSnapshots never creates a folder and deletes nothing when none exists` | Checks both remote side effects. |
| Lost access | Automated | [DriveSnapshotStorageTest.kt](../../core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveSnapshotStorageTest.kt) `deleteAllSnapshots is a no-op when drive_file is not granted` | Checks the no-access branch before directory lookup. |

## [backup-restore](../specs/backup-restore/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Newer backup appears | Automated | [BackupInteractorImplTest.kt](../../feature/settings/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/settings/domain/BackupInteractorImplTest.kt) `restore confirmation rechecks a newer backup instead of downloading the preview` | After the preview, a second listing introduces a newer incompatible backup. Its schema blocks download and replacement. |
| Unsupported schema | Automated | [BackupInteractorImplTest.kt](../../feature/settings/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/settings/domain/BackupInteractorImplTest.kt) `restoreLatest with backup schema newer than current returns BackupTooNew` | Both newer schema and missing migration tests verify no download and no replacement. |
| Missing undo | Automated | [RestoreRecoveryCoordinatorTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/domain/RestoreRecoveryCoordinatorTest.kt) `verified restore with missing N clears old P and succeeds with undo unavailable` | Finalization clears the former pointer and flags the previous version as unavailable. |
| Revert | Automated | [RuntimeGenerationSwapDeviceTest.kt](../../app/app/src/androidTest/kotlin/io/github/stslex/workeeper/app/RuntimeGenerationSwapDeviceTest.kt) `greenGate_restoreThenRollback_coherentGenerationHandover` | Checks matching undo, restored rows and a pending owner-specific success notice across in-process generations. RestoreDialogChoiceObserverTest covers acceptance. |

## [restore-recovery](../specs/restore-recovery/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Prepared | Automated | [RestoreRecoveryCoordinatorTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/domain/RestoreRecoveryCoordinatorTest.kt) `Prepared restore compensates from exact N under a fresh rollback owner` | A fresh compensation owner uses the prepared attempt’s exact undo despite another active pointer. |
| Corrupt journal | Automated | [RestoreRecoveryCoordinatorTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/domain/RestoreRecoveryCoordinatorTest.kt) `corrupt same-install protocol routes to recovery without a swap` | Corrupt local state requires the recovery surface and invokes no rollback. |
| Committed | Automated | [RestoreRecoveryCoordinatorTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/domain/RestoreRecoveryCoordinatorTest.kt) `Committed restore whose live verification fails compensates from exact N` | Failed verification invokes compensation exactly once using the committed attempt’s undo. |
| Missing assets | Automated | [RestoreRecoveryCoordinatorTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/domain/RestoreRecoveryCoordinatorTest.kt) `same-epoch Prepared restore with missing N remains RecoveryRequired` | Both this missing undo and the companion missing staged source case require recovery without finalization. |
| Foreign install | Automated | [ForeignInstallTransferIntegrationTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/domain/ForeignInstallTransferIntegrationTest.kt) `foreign transferred protocol is cleared and healthy B starts normally byte exact` | The destination clears transferred state and notices while retaining byte-identical live data. |
| Lost acknowledgement | Automated | [ForeignInstallTransferIntegrationTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/domain/ForeignInstallTransferIntegrationTest.kt) `lostAcknowledgementReplaysOneDurableNotice` | Reopens both preference files after a failed acknowledgement, replays the same owner, dismisses once and reopens again to verify no remaining notice. |
| Wrong pointer | Automated | [RestoreRecoveryCoordinatorTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/domain/RestoreRecoveryCoordinatorTest.kt) `restore success outbox cannot advertise a different active owner` | Owner mismatch requires recovery with zero dialog publications. |
| Independent undo | Automated | [RestoreRecoveryCoordinatorTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/domain/RestoreRecoveryCoordinatorTest.kt) `committed compensation from N clears only N and preserves unrelated active P` | Checks the conditional pointer update and both file deletion counts. |
| Unowned file | Automated | [RestoreRecoveryCoordinatorTest.kt](../../feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/domain/RestoreRecoveryCoordinatorTest.kt) `legacy unowned C without marker or availability is never guessed into a pointer` | An unowned legacy copy cannot manufacture an undo. |

## [telemetry](../specs/telemetry/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Burst | Automated | [FirebaseHolderDebounceTest.kt](../../core/core/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/core/logger/FirebaseHolderDebounceTest.kt) `eachRepeatExtendsTheTwoSecondSuppressionWindow` | The monotonic clock advances across one-second repeats, the exact two-second boundary and a gap of 2,001 ms. Only the first and last events reach the sink. |
| New event | Automated | [FirebaseHolderDebounceTest.kt](../../core/core/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/core/logger/FirebaseHolderDebounceTest.kt) `an analytics event is dropped only when its payload repeats` | Distinct colliding payloads reach analytics and the next identical payload is suppressed. |
| iOS holder | Automated | [IosTelemetryTest.kt](../../app/common/src/iosTest/kotlin/io/github/stslex/workeeper/IosTelemetryTest.kt) `loggingWithoutASinkLeavesPayloadsUnread` | Calling both iOS holders leaves the event parameters and exception message unread. The separate `verifyIosTelemetry` task checks for empty Unit implementations. |
| Sensitive state | Automated | [StoreTelemetryRedactionTest.kt](../../core/ui/mvi/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreTelemetryRedactionTest.kt) `entered values never reach analytics parameters or breadcrumbs` | Sentinel values are checked against emitted analytics and diagnostic messages. |

## [performance-traces](../specs/performance-traces/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Destination placement | Automated | [AndroidPerformanceProviderTest.kt](../../core/ui/mvi/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/performance/AndroidPerformanceProviderTest.kt) `theCommonFacadeRoutesEveryActionThroughTheAndroidFirebaseRouter` | Placing Home stops the Home navigation trace before the startup traces. |
| Other destination | Automated | [AndroidPerformanceProviderTest.kt](../../core/ui/mvi/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/performance/AndroidPerformanceProviderTest.kt) `unrelatedPlacementDoesNotFinishThePendingDestination` | Home placement leaves the pending Settings trace open. Settings placement stops it. |
| Superseded navigation | Automated | [AndroidPerformanceProviderTest.kt](../../core/ui/mvi/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/performance/AndroidPerformanceProviderTest.kt) `supersedingNavigationAbortsOnlyThePendingTrace` | The first trace stops with aborted=true. Placement stops only the successor and leaves it unmarked. |
| Rendering ends | Automated | [AndroidPerformanceProviderTest.kt](../../core/ui/mvi/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/performance/AndroidPerformanceProviderTest.kt) `stoppingRenderingPublishesAvailableCountersBeforeStoppingTheTrace` | StoreProcessorSceneIosTest checks disposal. The Android adapter forwards total, slow and frozen frame counters to the trace before stopping it. |
| Activity recreation | Automated | [AndroidPerformanceProviderTest.kt](../../core/ui/mvi/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/performance/AndroidPerformanceProviderTest.kt) `recreationStartsAnotherActivityTraceWithoutRepeatingAppStartup` | Cold and warm ActivityCreated events separated by ClearTraces produce two completed activity traces and one process trace. |
