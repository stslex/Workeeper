# Evidence for native iOS hosting

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Scene ownership, Native integrations, Epoch publication, Foreign state. Keep proposed extensions outside the current contract.

## Decisions

The scene owns its window. The application delegate owns the host and media services. The shared UI can only serve after local database admission and must have a retry path independent of that database.

## Evidence

- [iosApp/Workeeper/AppDelegate.swift](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/iosApp/Workeeper/AppDelegate.swift)
- [app/ios / WorkeeperHost.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/ios/src/iosMain/kotlin/io/github/stslex/workeeper/app/ios/WorkeeperHost.kt)
- [app/ios / IosRuntime.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/ios/src/iosMain/kotlin/io/github/stslex/workeeper/app/ios/IosRuntime.kt)
- [app/ios / IosAppGraph.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/ios/src/iosMain/kotlin/io/github/stslex/workeeper/app/ios/IosAppGraph.kt)
- [app/ios / IosInstallEpochSource.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/ios/src/iosMain/kotlin/io/github/stslex/workeeper/app/ios/IosInstallEpochSource.kt)
- [core/data / AppDatabaseFactory.ios.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/iosMain/kotlin/io/github/stslex/workeeper/core/data/database/AppDatabaseFactory.ios.kt)
- [app/ios / IosInstallEpochSourceTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosInstallEpochSourceTest.kt)
- [iosApp/WorkeeperTests/HostWindowTests.swift](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/iosApp/WorkeeperTests/HostWindowTests.swift)
- [iosApp/WorkeeperUITests/TrainingPersistenceTests.swift](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/iosApp/WorkeeperUITests/TrainingPersistenceTests.swift)
- [iosApp/Workeeper/AppleMedia.swift](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/iosApp/Workeeper/AppleMedia.swift)

## Risks / Trade-offs

The installed-app suite targets a simulator. Distribution signing, App Store readiness and physical iPhone qualification are outside this baseline.
