# Evidence for state and event processing

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Admission, Job ownership, Update discipline, Event delivery. Keep proposed extensions outside the current contract.

## Decisions

Screen state must survive recomposition while transient events must not replay simply because a collector reattaches. Cleanup must respect the owning application generation.

## Evidence

- [core/ui / BaseStore.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/mvi/BaseStore.kt)
- [core/ui / StoreProcessorImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/mvi/processor/StoreProcessorImpl.kt)
- [core/core / AppCoroutineScopeImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/core/src/commonMain/kotlin/io/github/stslex/workeeper/core/core/coroutine/scope/AppCoroutineScopeImpl.kt)
- [core/ui / StoreEventPressureTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreEventPressureTest.kt)
- [core/ui / StoreGenerationJoinTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreGenerationJoinTest.kt)
- [core/ui / StoreProcessorSceneIosTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/iosTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreProcessorSceneIosTest.kt)
- [lint-rules/src / MviStoreStateRule.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/main/kotlin/io/github/stslex/workeeper/lint_rules/MviStoreStateRule.kt)
- [lint-rules/src / MviStateImmutabilityRule.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/main/kotlin/io/github/stslex/workeeper/lint_rules/MviStateImmutabilityRule.kt)
- [documentation/compose-state-discipline.md](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/documentation/compose-state-discipline.md)

## Risks / Trade-offs

A suspending fallback handles buffer pressure with subscribers. It does not imply a durable event queue across process death.
