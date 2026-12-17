# Evidence for live workout editing

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Session loading, Back handling, Exercise status, Completion positions, External edits, Visible values, Completion, Reset. Keep proposed extensions outside the current contract.

## Decisions

Visible set rows combine persisted data, local drafts and planned positions. Saving the visible list on every keystroke would turn unfinished input into completed sets.

## Evidence

- [feature/live-workout / LiveWorkoutGraph.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/ui/LiveWorkoutGraph.kt)
- [feature/live-workout / ClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandler.kt)
- [feature/live-workout / CommonHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/CommonHandler.kt)
- [feature/live-workout / ExercisePickerHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ExercisePickerHandler.kt)
- [feature/live-workout / ExerciseDoneRule.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/ExerciseDoneRule.kt)
- [feature/live-workout / ExerciseDoneRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/ExerciseDoneRuleTest.kt)
- [feature/live-workout / LiveSetDraftBehaviorTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/LiveSetDraftBehaviorTest.kt)
- [feature/live-workout / LiveSetVisibleRowsResolverTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/mapper/LiveSetVisibleRowsResolverTest.kt)
- [feature/live-workout / CommonHandlerExternalWritesTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/CommonHandlerExternalWritesTest.kt)
- [feature/live-workout / ExercisePickerHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ExercisePickerHandlerTest.kt)
- [feature/live-workout / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/mvi/handler/ClickHandlerTest.kt)

## Risks / Trade-offs

An in-memory draft can affect completion on screen. Resume reconstructs from stored sets and plans and does not promise to recover every uncommitted edit.
