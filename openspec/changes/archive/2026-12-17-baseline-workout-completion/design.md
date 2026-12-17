# Evidence for workout completion

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Finish prompt, Atomic finish, Plan replacement, Cancellation, Picker safety, Attachment and lifetime, Deferred removal. Keep proposed extensions outside the current contract.

## Decisions

Completion writes plans and session history together. A one-off exercise has no template row to receive a plan, so its work must go to the exercise itself.

## Evidence

- [feature/live-workout / LiveWorkoutScreen.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/ui/LiveWorkoutScreen.kt)
- [feature/live-workout / LiveWorkoutInteractorImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImpl.kt)
- [feature/live-workout / DialogClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/DialogClickHandler.kt)
- [feature/live-workout / ExercisePickerHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ExercisePickerHandler.kt)
- [feature/live-workout / DialogClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/DialogClickHandlerTest.kt)
- [core/data / SessionRepositoryImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImpl.kt)
- [core/data / SessionRepositoryImplFinishAtomicDbTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplFinishAtomicDbTest.kt)
- [core/data / SessionRepositoryImplPlanAttachedDbTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplPlanAttachedDbTest.kt)
- [core/data / PlanUpdateRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/sets/PlanUpdateRuleTest.kt)

## Risks / Trade-offs

The standalone PlanUpdateRule tests describe growth without shrinking. The live finish path uses the nonempty performed list directly. A shorter-plan integration check remains a coverage gap.
