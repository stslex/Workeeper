# Evidence for Android automatic backup

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Scheduling, Worker results, Recovery. Keep proposed extensions outside the current contract.

## Decisions

The periodic job and immediate bootstrap job have different identities. Cancelling a schedule should not inadvertently remove a manual request.

## Evidence

- [core/data / BackupScheduler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/worker/src/main/kotlin/io/github/stslex/workeeper/core/data/backup/worker/scheduler/BackupScheduler.kt)
- [core/data / BackupSchedulerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/scheduler/BackupSchedulerTest.kt)
- [core/data / BackupWorker.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/worker/src/main/kotlin/io/github/stslex/workeeper/core/data/backup/worker/BackupWorker.kt)
- [core/data / BackupWorkerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/worker/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/worker/BackupWorkerTest.kt)
- [feature/settings / BackupClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/settings/src/androidMain/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/BackupClickHandler.kt)
- [feature/settings / BackupClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/settings/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/BackupClickHandlerTest.kt)
- [core/data / BackupPreferencesRepositoryImplTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/scheduling/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/scheduling/BackupPreferencesRepositoryImplTest.kt)

## Risks / Trade-offs

Work intervals express scheduling constraints. They do not guarantee an exact execution time or successful notification delivery.
