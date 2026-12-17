# Evidence for plan editing and resolution

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Set editing, Type control, Leaving the editor, Plan priority. Keep proposed extensions outside the current contract.

## Decisions

A missing template plan permits an exercise default. An explicit empty plan and an exercise added for a single workout carry different intent.

## Evidence

- [feature/plan-editor / PlanEditorScreen.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/plan-editor/src/commonMain/kotlin/io/github/stslex/workeeper/feature/plan_editor/ui/PlanEditorScreen.kt)
- [feature/plan-editor / PlanEditorInteractorImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/plan-editor/src/commonMain/kotlin/io/github/stslex/workeeper/feature/plan_editor/domain/PlanEditorInteractorImpl.kt)
- [core/data / TrainingExerciseDao.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/training/TrainingExerciseDao.kt)
- [feature/plan-editor / ClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/plan-editor/src/commonMain/kotlin/io/github/stslex/workeeper/feature/plan_editor/ui/mvi/handler/ClickHandler.kt)
- [feature/plan-editor / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/plan-editor/src/commonTest/kotlin/io/github/stslex/workeeper/feature/plan_editor/mvi/handler/ClickHandlerTest.kt)
- [feature/plan-editor / NavigationHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/plan-editor/src/commonTest/kotlin/io/github/stslex/workeeper/feature/plan_editor/mvi/handler/NavigationHandlerTest.kt)
- [feature/live-workout / LiveWorkoutInteractorImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImpl.kt)
- [feature/live-workout / LiveWorkoutInteractorImplTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonTest/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImplTest.kt)
- [core/data / SessionRepositoryImplPlanAttachedDbTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/session/SessionRepositoryImplPlanAttachedDbTest.kt)

## Risks / Trade-offs

Keep loading and editing separate from the plan replacement performed at workout completion. A detached exercise in a template workout can still send the template ID to an update-only editor. Verify separately whether a save with no matching row silently loses that edit.
