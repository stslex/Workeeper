# Evidence for archiving and deletion

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Archive eligibility, Restore, Exercise detail, Training detail, Archive confirmation. Keep proposed extensions outside the current contract.

## Decisions

Archiving preserves history. The archive confirmation and the exercise detail undo window have different deletion timing and different eligibility checks.

## Evidence

- [feature/single-training / SingleTrainingInteractorImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/single-training/src/commonMain/kotlin/io/github/stslex/workeeper/feature/single_training/domain/SingleTrainingInteractorImpl.kt)
- [feature/single-training / ClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/single-training/src/commonMain/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandler.kt)
- [feature/archive / ArchiveInteractorImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/archive/src/commonMain/kotlin/io/github/stslex/workeeper/feature/archive/domain/ArchiveInteractorImpl.kt)
- [feature/archive / ArchiveClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/archive/src/commonTest/kotlin/io/github/stslex/workeeper/feature/archive/mvi/handler/ArchiveClickHandlerTest.kt)
- [feature/archive / ArchiveFeatureSceneIosTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/archive/src/iosTest/kotlin/io/github/stslex/workeeper/feature/archive/ArchiveFeatureSceneIosTest.kt)
- [feature/exercise / ExerciseDeferredDeleteDbTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ExerciseDeferredDeleteDbTest.kt)
- [core/data / ExerciseRepositoryImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/exercise/exercise/ExerciseRepositoryImpl.kt)
- [core/data / TrainingRepositoryImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/exercise/training/TrainingRepositoryImpl.kt)
- [feature/exercise / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt)

## Risks / Trade-offs

A pending detail removal is transient. A process death during the undo window leaves the stored exercise intact.
