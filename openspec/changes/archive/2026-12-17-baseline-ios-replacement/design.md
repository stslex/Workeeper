# Evidence for iOS database replacement

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Preflight and switch, Prepared replay, Committed replay. Keep proposed extensions outside the current contract.

## Decisions

The internal host can replace a local database without restarting the process. Journal state makes a rename distinguishable from a durable commit on the next launch.

## Evidence

- [app/ios / IosReplacement.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/ios/src/iosMain/kotlin/io/github/stslex/workeeper/app/ios/IosReplacement.kt)
- [app/ios / IosReplacementPreflight.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/ios/src/iosMain/kotlin/io/github/stslex/workeeper/app/ios/IosReplacementPreflight.kt)
- [app/ios / IosRuntimeTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosRuntimeTest.kt)
- [app/ios / IosReplacementPreflightTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosReplacementPreflightTest.kt)
- [app/ios / IosJournalOwnershipTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosJournalOwnershipTest.kt)
- [iosApp/WorkeeperUITests/ReplacementRowsTests.swift](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/iosApp/WorkeeperUITests/ReplacementRowsTests.swift)

## Risks / Trade-offs

The Phase 9 document still carries proposal language. The internal entry and synthetic fixtures do not expose a user import action or cloud provider.
