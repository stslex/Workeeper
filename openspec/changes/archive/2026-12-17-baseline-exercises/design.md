# Evidence for exercise management

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Visible catalog, Page states, Selection, Name validation, Weight removal, Draft lifetime. Keep proposed extensions outside the current contract.

## Decisions

The active list, archived exercises and session-only records share storage. Visibility and editing need distinct rules to prevent accidental exposure or loss.

## Evidence

- [core/data / ExerciseDao.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/exercise/ExerciseDao.kt)
- [core/data / ExerciseRepositoryImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/exercise/exercise/ExerciseRepositoryImpl.kt)
- [feature/all-exercises / AllExercisesInteractorImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/all-exercises/src/commonMain/kotlin/io/github/stslex/workeeper/feature/all_exercises/domain/AllExercisesInteractorImpl.kt)
- [feature/all-exercises / AllExercisesFeatureSceneIosTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/all-exercises/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_exercises/AllExercisesFeatureSceneIosTest.kt)
- [core/data / ExerciseRepositoryImplDbTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/exercise/ExerciseRepositoryImplDbTest.kt)
- [feature/exercise / ClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandler.kt)
- [feature/exercise / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt)
- [feature/exercise / ExerciseDirtyStateTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/store/ExerciseDirtyStateTest.kt)

## Risks / Trade-offs

An older exercise specification mentions tag intersection. The current list uses the statistics projection with an any-tag predicate. See the tags contract.
