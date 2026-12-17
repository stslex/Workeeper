# Evidence for past sessions

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Session access, Inline correction, Structure and deletion. Keep proposed extensions outside the current contract.

## Decisions

History edits can arrive faster than a write completes. Each set needs independent validation and recovery to avoid persisting an older edit after invalid input.

## Evidence

- [feature/past-session / InputHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/past-session/src/commonMain/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/InputHandler.kt)
- [feature/past-session / ClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/past-session/src/commonMain/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/ClickHandler.kt)
- [feature/past-session / InputHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/InputHandlerTest.kt)
- [feature/past-session / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/past-session/src/commonTest/kotlin/io/github/stslex/workeeper/feature/past_session/mvi/handler/ClickHandlerTest.kt)
- [core/data / SessionRepositoryImplReadDbTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplReadDbTest.kt)
- [core/data / SessionDaoPagedRecentWithStatsTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/session/SessionDaoPagedRecentWithStatsTest.kt)

## Risks / Trade-offs

Debounce timing is a logical delay. Scheduler tests do not establish device latency.
