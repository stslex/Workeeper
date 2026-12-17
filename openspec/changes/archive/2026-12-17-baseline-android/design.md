# Evidence for Android launch and platform services

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Launch priority, Recovery actions, Platform data boundaries. Keep proposed extensions outside the current contract.

## Decisions

Recovery can run before normal UI admission. An interrupted restore and a startup migration error require different recovery actions.

## Evidence

- [app/app / MainActivity.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/main/java/io/github/stslex/workeeper/MainActivity.kt)
- [app/app / AndroidManifest.xml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/main/AndroidManifest.xml)
- [feature/recovery / RecoveryActivity.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/recovery/src/main/kotlin/io/github/stslex/workeeper/feature/recovery/RecoveryActivity.kt)
- [feature/recovery / RecoveryActivityState.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/recovery/src/main/kotlin/io/github/stslex/workeeper/feature/recovery/RecoveryActivityState.kt)
- [app/app / RecoveryBackupRulesTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/test/kotlin/io/github/stslex/workeeper/app/RecoveryBackupRulesTest.kt)
- [app/app / RecoveryLaunchBoundaryTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/androidTest/kotlin/io/github/stslex/workeeper/app/RecoveryLaunchBoundaryTest.kt)
- [core/core / AndroidCameraPermissionTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/core/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/core/platform/AndroidCameraPermissionTest.kt)

## Risks / Trade-offs

Android system backup and the in-app Drive backup are separate. Manifest policy cannot prove how each device vendor transfers data.
