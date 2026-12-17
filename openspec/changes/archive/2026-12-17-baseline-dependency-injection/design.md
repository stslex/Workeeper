# Evidence for Metro graph lifetime

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Graph boundaries, Store retention. Keep proposed extensions outside the current contract.

## Decisions

An app singleton can survive many destinations. Sharing feature handlers at that scope would also share mutable Store bindings across entries.

## Evidence

- [core/ui / MetroStoreProcessor.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/mvi/processor/MetroStoreProcessor.kt)
- [lint-rules/src / MetroScopeRule.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/main/kotlin/io/github/stslex/workeeper/lint_rules/MetroScopeRule.kt)
- [lint-rules/src / MetroScopeRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/MetroScopeRuleTest.kt)
- [lint-rules/src / MetroScopeRuleNavigationTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/MetroScopeRuleNavigationTest.kt)
- [lint-rules/src / ContributesBindingScopeRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/ContributesBindingScopeRuleTest.kt)
- [lint-rules/src / ContributesToScopeRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/ContributesToScopeRuleTest.kt)
- [app/app / AppGraphIdentityTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/test/kotlin/io/github/stslex/workeeper/di/AppGraphIdentityTest.kt)
- [core/ui / AppFeatureScopeTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/androidDeviceTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/AppFeatureScopeTest.kt)

## Risks / Trade-offs

Constructor-rule exemptions do not change the required runtime ownership of feature handlers.
