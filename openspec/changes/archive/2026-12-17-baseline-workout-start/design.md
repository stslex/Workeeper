# Evidence for workout entry on Android and iOS

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Template selection, Blank workout, Quick Start from Home, Track Now, Conflict presentation, Conflict resolution. Keep proposed extensions outside the current contract.

## Decisions

A template can match the active workout. Track Now starts from an exercise and needs its own conflict rule. Treating every entry point as a fresh start can orphan an in-progress session.

## Evidence

- [core/data / SessionConflictResolver.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionConflictResolver.kt)
- [core/data / SessionConflictResolverTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionConflictResolverTest.kt)
- [feature/home / ClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/home/src/commonMain/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandler.kt)
- [feature/single-training / ClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/single-training/src/commonMain/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandler.kt)
- [feature/exercise / ResolveTrackNowConflictUseCaseImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/feature/exercise/domain/usecase/ResolveTrackNowConflictUseCaseImpl.kt)
- [feature/exercise / StartTrackNowSessionUseCaseImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/feature/exercise/domain/usecase/StartTrackNowSessionUseCaseImpl.kt)
- [feature/exercise / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt)
- [feature/all-trainings / StartBlankGateTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/all-trainings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/mvi/store/StartBlankGateTest.kt)
- [feature/live-workout / CommonHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/CommonHandler.kt)
- [feature/live-workout / CommonHandlerExternalWritesTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/CommonHandlerExternalWritesTest.kt)
- [feature/home / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt)

## Risks / Trade-offs

The blank-start visibility test covers the training list. It does not establish a database uniqueness guarantee for concurrent requests.
