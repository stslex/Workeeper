# Evidence for relational workout data

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Session ownership, Exercise identity, Template membership, Set address. Keep proposed extensions outside the current contract.

## Decisions

A template describes intended work, while a session holds performed work. The two lifetimes determine which deletes can cascade and which references must stay valid.

## Evidence

- [core/data / AppDatabase.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/AppDatabase.kt)
- [core/data / TrainingExerciseEntity.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/training/TrainingExerciseEntity.kt)
- [core/data / SessionEntity.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/session/SessionEntity.kt)
- [core/data / ExerciseEntity.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/exercise/ExerciseEntity.kt)
- [core/data / PerformedExerciseEntity.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/session/PerformedExerciseEntity.kt)
- [core/data / SetEntity.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/session/model/SetEntity.kt)
- [core/data / ExerciseRepositoryDuplicateNameDeviceTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidDeviceTest/kotlin/io/github/stslex/workeeper/core/data/exercise/exercise/ExerciseRepositoryDuplicateNameDeviceTest.kt)
- [core/data / SessionRepositoryImplWriteDbTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplWriteDbTest.kt)
- [core/data / SessionRepositoryImplFinishAtomicDbTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplFinishAtomicDbTest.kt)

## Risks / Trade-offs

Foreign keys describe storage effects. Each user surface applies its own eligibility rules before requesting deletion.
