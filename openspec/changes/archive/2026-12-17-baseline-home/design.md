# Evidence for Home and start card

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Activity links, Destinations, Activity modes, Suggestions. Keep proposed extensions outside the current contract.

## Decisions

The selected mode can have insufficient data. The displayed content determines whether a tap can safely start a particular template.

## Evidence

- [feature/home / ObserveStartCardReadoutUseCaseImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/home/src/commonMain/kotlin/io/github/stslex/workeeper/feature/home/domain/usecase/ObserveStartCardReadoutUseCaseImpl.kt)
- [feature/home / ObserveStartCardReadoutUseCaseTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/domain/usecase/ObserveStartCardReadoutUseCaseTest.kt)
- [feature/home / ObserveWeekReadoutUseCaseTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/domain/usecase/ObserveWeekReadoutUseCaseTest.kt)
- [core/data / StartCardReadoutQueriesDbTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/StartCardReadoutQueriesDbTest.kt)
- [feature/home / HomeStartCardSeedTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/store/HomeStartCardSeedTest.kt)
- [feature/home / ClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/home/src/commonMain/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandler.kt)
- [feature/home / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/home/src/commonTest/kotlin/io/github/stslex/workeeper/feature/home/mvi/handler/ClickHandlerTest.kt)

## Risks / Trade-offs

Calendar windows depend on the local time zone. Fixed durations would change results around daylight-saving transitions.
