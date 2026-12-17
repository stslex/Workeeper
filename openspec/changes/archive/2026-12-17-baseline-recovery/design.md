# Evidence for Android restore and recovery

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Latest compatible input, Single undo, Replay, Terminal delivery. Keep proposed extensions outside the current contract.

## Decisions

The active undo reference, the transaction journal and the pending notification can survive different failures. Recovery must honor the recorded owner before publishing an outcome.

## Evidence

- [feature/settings / RestoreLatestBackupUseCase.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/settings/src/androidMain/kotlin/io/github/stslex/workeeper/feature/settings/domain/usecase/RestoreLatestBackupUseCase.kt)
- [feature/recovery / RestoreRecoveryCoordinator.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/recovery/src/main/kotlin/io/github/stslex/workeeper/feature/recovery/domain/RestoreRecoveryCoordinator.kt)
- [feature/recovery / RestoreRecoveryCoordinatorTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/domain/RestoreRecoveryCoordinatorTest.kt)
- [app/app / RestoreTransactionIntegrationTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/RestoreTransactionIntegrationTest.kt)
- [feature/recovery / ForeignInstallTransferIntegrationTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/domain/ForeignInstallTransferIntegrationTest.kt)
- [core/data / RestoreOwnerIdTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/api/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/backup/api/restore/RestoreOwnerIdTest.kt)
- [feature/recovery / RestoreDialogChoiceObserverTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/recovery/src/test/kotlin/io/github/stslex/workeeper/feature/recovery/RestoreDialogChoiceObserverTest.kt)

## Risks / Trade-offs

The historical interrupted-restore path is separate from the current attempt-owned journal. A generic newest-file search cannot establish ownership.
