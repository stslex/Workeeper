# Evidence for verification evidence

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Local gates, Hosted evidence, Mutation controls, Native coverage, Device suite selection, Screenshot coverage. Keep proposed extensions outside the current contract.

## Decisions

Successful task scheduling can hide reused or stale results. Gate evidence depends on executable identities and fresh outcomes, especially for platform-specific suites.

## Evidence

- [build-logic/convention / CiVerificationConventionPlugin.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/main/kotlin/io/github/stslex/workeeper/CiVerificationConventionPlugin.kt)
- [build-logic/convention / CiVerificationAntiVacuityTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/test/kotlin/CiVerificationAntiVacuityTest.kt)
- [build-logic/convention / JUnitIdentityVerifierTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/test/kotlin/JUnitIdentityVerifierTest.kt)
- [build-logic/convention / KmpDeviceBinariesTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/test/kotlin/KmpDeviceBinariesTest.kt)
- [build-logic/convention / VerifyJUnitIdentitiesTaskTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/test/kotlin/VerifyJUnitIdentitiesTaskTest.kt)
- [lint-rules/src / InstrumentedSuiteSelectorRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/InstrumentedSuiteSelectorRuleTest.kt)
- [gradle/verification/host-unit-test-floor.json](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/gradle/verification/host-unit-test-floor.json)
- [gradle/golden-gate.gradle.kts](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/gradle/golden-gate.gradle.kts)
- [documentation/mockups/mutation_harness.py](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/documentation/mockups/mutation_harness.py)

## Risks / Trade-offs

The screenshot script is attached by individual modules and counts direct PNG children. Its liveness check does not prove that every possible module is wired.
