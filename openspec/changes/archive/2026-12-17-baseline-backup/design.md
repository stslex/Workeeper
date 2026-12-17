# Evidence for Android Google Drive backup

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Required grant, Token failure, Snapshot format, Retention. Keep proposed extensions outside the current contract.

## Decisions

Access to hidden backup files and permission to write a visible JSON export are separate grants. A partial sign-in must never imply access to backup data.

## Evidence

- [core/data / DriveAuthScopes.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/google-drive/src/main/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/auth/DriveAuthScopes.kt)
- [core/data / DriveBackupAuth.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/google-drive/src/main/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/auth/DriveBackupAuth.kt)
- [core/data / DriveBackupAuthTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/auth/DriveBackupAuthTest.kt)
- [core/data / DriveBackupStorage.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/google-drive/src/main/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveBackupStorage.kt)
- [core/data / ManifestPropertiesMapper.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/google-drive/src/main/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/manifest/ManifestPropertiesMapper.kt)
- [core/data / ManifestPropertiesMapperTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/manifest/ManifestPropertiesMapperTest.kt)
- [core/data / DriveBackupStorageTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/DriveBackupStorageTest.kt)
- [core/data / RotationPolicyTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/backup/google-drive/src/test/kotlin/io/github/stslex/workeeper/core/data/backup/google_drive/storage/RotationPolicyTest.kt)
- [feature/settings / BackupClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/settings/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/BackupClickHandlerTest.kt)

## Risks / Trade-offs

Drive app properties hold the manifest on the uploaded file. Do not depend on a separate manifest object or assume a successful rotation when cleanup fails.
