# Evidence for optional Android JSON export

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Consent and independence, Content, Visible files. Keep proposed extensions outside the current contract.

## Decisions

A human-visible export can expose workout data outside the backup area. Its permission, storage and failure semantics must remain independent of binary restore.

## Evidence

- [core/data / SnapshotExportRunnerImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/google-drive/src/main/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/SnapshotExportRunnerImpl.kt)
- [core/data / SnapshotExportRunnerImplTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/SnapshotExportRunnerImplTest.kt)
- [core/data / DriveSnapshotStorage.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/google-drive/src/main/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveSnapshotStorage.kt)
- [core/data / DriveSnapshotStorageTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveSnapshotStorageTest.kt)
- [core/data / DatabaseJsonExporterImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/export/DatabaseJsonExporterImpl.kt)
- [core/data / DatabaseJsonExporterImplTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/export/DatabaseJsonExporterImplTest.kt)
- [core/data / BackupWorker.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/worker/src/main/kotlin/io/github/stslex/workeeper/core/data/backup/worker/BackupWorker.kt)
- [feature/settings / BackupClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/settings/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/BackupClickHandlerTest.kt)

## Risks / Trade-offs

Deletion is best effort. Turning off export cannot guarantee immediate removal of inaccessible remote files.
