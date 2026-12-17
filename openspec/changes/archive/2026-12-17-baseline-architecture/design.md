# Evidence for module and navigation boundaries

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Feature dependencies, Mapping, Command boundary, Route state. Keep proposed extensions outside the current contract.

## Decisions

Cross-feature behavior needs stable boundaries across host implementations. A lifecycle owner or a platform back stack retained by a long-lived dependency would outlive the UI it represents.

## Evidence

- [feature/exercise / ExerciseInteractorImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/feature/exercise/domain/ExerciseInteractorImpl.kt)
- [feature/single-training / SingleTrainingInteractorImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/single-training/src/commonMain/kotlin/io/github/stslex/workeeper/feature/single_training/domain/SingleTrainingInteractorImpl.kt)
- [feature/live-workout / LiveWorkoutInteractorImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/live-workout/src/commonMain/kotlin/io/github/stslex/workeeper/feature/live_workout/domain/LiveWorkoutInteractorImpl.kt)
- [lint-rules/src / DomainLayerPurityRule.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/main/kotlin/io/github/stslex/workeeper/lint_rules/DomainLayerPurityRule.kt)
- [lint-rules/src / DomainLayerNoUiRule.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/main/kotlin/io/github/stslex/workeeper/lint_rules/DomainLayerNoUiRule.kt)
- [lint-rules/src / UiLayerNoDataRule.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/main/kotlin/io/github/stslex/workeeper/lint_rules/UiLayerNoDataRule.kt)
- [lint-rules/src / DomainLayerPurityRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/DomainLayerPurityRuleTest.kt)
- [lint-rules/src / UiLayerNoDataRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/UiLayerNoDataRuleTest.kt)
- [core/ui / Navigator.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/navigation/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/navigation/Navigator.kt)
- [app/common / NavigatorEventBus.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/common/src/commonMain/kotlin/io/github/stslex/workeeper/navigation/NavigatorEventBus.kt)
- [app/common / NavigatorExt.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/common/src/commonMain/kotlin/io/github/stslex/workeeper/navigation/NavigatorExt.kt)
- [core/ui / ScreenSerializationTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/navigation/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/navigation/ScreenSerializationTest.kt)
- [documentation/architecture.md](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/documentation/architecture.md)

## Risks / Trade-offs

ExerciseInteractorImpl.archive delegates to a use case. SingleTrainingInteractorImpl.archive and LiveWorkoutInteractorImpl.loadSession still orchestrate directly. The import rules enforce a subset of the architectural contract. An allowed import does not automatically make a repository model a valid public domain type.
