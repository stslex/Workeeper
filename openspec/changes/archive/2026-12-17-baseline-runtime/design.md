# Evidence for application lifecycle

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Startup order, Retirement, Before mutation, Ownership boundary. Keep proposed extensions outside the current contract.

## Decisions

Replacing a database while readers or feature jobs still hold the previous generation risks stale writes. Admission and retirement define when work can safely cross that boundary.

## Evidence

- [app/app / AppRuntime.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/main/java/io/github/stslex/workeeper/runtime/AppRuntime.kt)
- [app/app / GenerationQuiescer.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/main/java/io/github/stslex/workeeper/runtime/GenerationQuiescer.kt)
- [app/app / ReplacementMechanics.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/main/java/io/github/stslex/workeeper/runtime/ReplacementMechanics.kt)
- [app/app / StartupProcessor.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/main/java/io/github/stslex/workeeper/runtime/StartupProcessor.kt)
- [app/app / AppRuntimeReplacementTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/AppRuntimeReplacementTest.kt)
- [app/app / StartupProcessorTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/StartupProcessorTest.kt)
- [app/app / UiAdmissionRaceTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/androidTest/kotlin/io/github/stslex/workeeper/app/UiAdmissionRaceTest.kt)
- [core/ui / StoreGenerationJoinTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreGenerationJoinTest.kt)
- [app/app / UiAdmissionGateTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/test/kotlin/io/github/stslex/workeeper/runtime/UiAdmissionGateTest.kt)

## Risks / Trade-offs

A refusal before claiming the journal differs from an ambiguous claim. Treating both as harmless retries could reopen an unsafe generation.
