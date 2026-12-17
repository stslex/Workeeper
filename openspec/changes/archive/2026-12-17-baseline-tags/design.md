# Evidence for exercise and training tags

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Tag identity, Any matching tag. Keep proposed extensions outside the current contract.

## Decisions

Filtering and assigning tags use the same tag identities. A matching name can resolve asynchronously after selection has already changed.

## Evidence

- [core/data / ExerciseRepositoryImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/exercise/exercise/ExerciseRepositoryImpl.kt)
- [core/data / ExerciseRepositoryImplDbTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/exercise/ExerciseRepositoryImplDbTest.kt)
- [core/data / TagDao.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/tag/TagDao.kt)
- [core/data / TagRepositoryImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/exercise/tags/TagRepositoryImpl.kt)
- [core/data / TagRepositoryImplDbTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/tags/TagRepositoryImplDbTest.kt)
- [core/data / ExerciseDao.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/exercise/ExerciseDao.kt)
- [core/data / TrainingDao.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/training/TrainingDao.kt)
- [feature/all-exercises / PagingHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/all-exercises/src/commonMain/kotlin/io/github/stslex/workeeper/feature/all_exercises/mvi/handler/PagingHandler.kt)
- [feature/exercise / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt)
- [feature/single-training / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt)
- [documentation/feature-specs/v2.0-foundations.md](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/documentation/feature-specs/v2.0-foundations.md)

## Risks / Trade-offs

The historical AND wording in exercises.md is superseded by the OR decision and the list queries. Single-tag coverage alone cannot distinguish the two.
