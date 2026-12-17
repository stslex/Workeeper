# Evidence for shared settings

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Preferences, General actions, Backup visibility. Keep proposed extensions outside the current contract.

## Decisions

Backup availability is platform-specific. Hiding general settings with the backup controls would also remove valid theme and navigation choices on iOS.

## Evidence

- [feature/settings / SettingsInteractorImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/settings/src/commonMain/kotlin/io/github/stslex/workeeper/feature/settings/domain/SettingsInteractorImpl.kt)
- [feature/settings / SettingsInteractorImplTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/settings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/settings/domain/SettingsInteractorImplTest.kt)
- [feature/settings / SettingsClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/settings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/SettingsClickHandlerTest.kt)
- [feature/settings / SettingsInputHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/settings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/SettingsInputHandlerTest.kt)
- [feature/settings / SettingsUnavailableBackupTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/settings/src/iosTest/kotlin/io/github/stslex/workeeper/feature/settings/SettingsUnavailableBackupTest.kt)
- [feature/settings / UnavailableSettingsBackupHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/settings/src/iosMain/kotlin/io/github/stslex/workeeper/feature/settings/mvi/handler/UnavailableSettingsBackupHandler.kt)
- [feature/settings / SettingsLaunchersTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/settings/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/settings/ui/SettingsLaunchersTest.kt)

## Risks / Trade-offs

The unused restart navigation action does not prove a user-triggered restart. Restore and recovery own the actual restart paths.
