# Evidence for shared Kotlin and Compose libraries

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Build targets, Android binary interface, Task compatibility, Ownership checks, Shared resources. Keep proposed extensions outside the current contract.

## Decisions

Migrated code must be compiled and tested on its declared targets. An alias that succeeds without its actual task could conceal a broken migration.

## Evidence

- [build-logic/convention / KmpLibraryConventionPlugin.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/main/kotlin/KmpLibraryConventionPlugin.kt)
- [build-logic/convention / KmpComposeLibraryConventionPlugin.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/main/kotlin/KmpComposeLibraryConventionPlugin.kt)
- [build-logic/convention / VerifyKmpSourceOwnership.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/main/kotlin/VerifyKmpSourceOwnership.kt)
- [build-logic/convention / VerifyKmpDependencyEdges.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/main/kotlin/VerifyKmpDependencyEdges.kt)
- [build-logic/convention / VerifyKmpResourceContracts.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/main/kotlin/VerifyKmpResourceContracts.kt)
- [build-logic/convention / KmpNativeTargetsTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt)
- [build-logic/convention / KmpResourceContractsTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/test/kotlin/KmpResourceContractsTest.kt)
- [lint-rules/src / KmpSharedContractsRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/KmpSharedContractsRuleTest.kt)
- [core/ui / MviJvmAbiTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/MviJvmAbiTest.kt)
- [gradle/kmp-migration-edges.json](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/gradle/kmp-migration-edges.json)

## Risks / Trade-offs

Compile, simulator execution, device linking and hardware acceptance provide different evidence. Test aliases depend on the applied plugins.
