# Evidence for training templates

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Template visibility, Batch archive, Minimum content, Card editing, Save boundary. Keep proposed extensions outside the current contract.

## Decisions

The reusable template and the exercise cards edited inside it form one draft. Restoring only the name on discard would lose exercise order and plan edits.

## Evidence

- [core/data / TrainingDao.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/training/TrainingDao.kt)
- [core/data / TrainingRepositoryImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/exercise/training/TrainingRepositoryImpl.kt)
- [core/data / TrainingRepositoryImplDbTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/training/TrainingRepositoryImplDbTest.kt)
- [feature/all-trainings / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/all-trainings/src/commonTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/mvi/handler/ClickHandlerTest.kt)
- [feature/all-trainings / AllTrainingsFeatureSceneIosTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/all-trainings/src/iosTest/kotlin/io/github/stslex/workeeper/feature/all_trainings/AllTrainingsFeatureSceneIosTest.kt)
- [feature/single-training / ClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/single-training/src/commonMain/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandler.kt)
- [feature/single-training / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/single-training/src/commonTest/kotlin/io/github/stslex/workeeper/feature/single_training/mvi/handler/ClickHandlerTest.kt)

## Risks / Trade-offs

The batch action uses archive semantics even where an internal action name says delete. Destructive removal has a separate confirmation path.
