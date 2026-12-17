# Evidence for static checks and local hooks

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Staged selection, Verification mode, Project rules, UI guardrails. Keep proposed extensions outside the current contract.

## Decisions

The installed hook selects changes using the Git index. Its success cannot substitute for Android Lint or the broader CI checks.

## Evidence

- [.githooks/pre-commit](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.githooks/pre-commit)
- [build-logic/convention / LintConventionPlugin.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/main/kotlin/LintConventionPlugin.kt)
- [build-logic/convention / ConfigureLint.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/main/kotlin/io/github/stslex/workeeper/ConfigureLint.kt)
- [lint-rules/src / MviHandlerConstructorRule.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/main/kotlin/io/github/stslex/workeeper/lint_rules/MviHandlerConstructorRule.kt)
- [lint-rules/src / MviHandlerConstructorRuleNavigationTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/MviHandlerConstructorRuleNavigationTest.kt)
- [lint-rules/src / InstrumentedSuiteSelectorRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/InstrumentedSuiteSelectorRuleTest.kt)
- [lint-rules/src / PagingCollectionRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/PagingCollectionRuleTest.kt)
- [lint-rules/src / NumericFontFamilyOnLocalizedTextRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/NumericFontFamilyOnLocalizedTextRuleTest.kt)
- [lint-rules/src / NoActualForExpectSuppressionRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/NoActualForExpectSuppressionRuleTest.kt)
- [lint-rules/src / WearDataLayerApiRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/WearDataLayerApiRuleTest.kt)

## Risks / Trade-offs

The literal NavigationHandler constructor exemption is narrower than a suffix match. The architecture still calls for injection. Older agent hook descriptions overstated the local checks.
