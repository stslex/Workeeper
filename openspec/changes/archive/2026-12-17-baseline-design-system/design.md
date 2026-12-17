# Evidence for shared visual and interaction rules

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Color coverage, Continuity motion, Compose controls. Keep proposed extensions outside the current contract.

## Decisions

Motion, color and typography must agree across screens. A screenshot cannot validate every intermediate animation color or accessible control state.

## Evidence

- [core/ui / ContinuityMotion.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/ContinuityMotion.kt)
- [core/ui / FadeOut.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/FadeOut.kt)
- [core/ui / AppMotion.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/AppMotion.kt)
- [core/ui / ContinuityMotionTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/ContinuityMotionTest.kt)
- [core/ui / FadeOutTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/FadeOutTest.kt)
- [core/ui / ContrastGateTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/contrast/ContrastGateTest.kt)
- [core/ui / AppTypographyContractTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/AppTypographyContractTest.kt)
- [core/ui / AccessibilitySemanticsTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/components/AccessibilitySemanticsTest.kt)
- [lint-rules/src / PagingCollectionRuleTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/PagingCollectionRuleTest.kt)
- [documentation/design-system.md](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/documentation/design-system.md)

## Risks / Trade-offs

Contrast coverage is limited to declared pairs and explicit exclusions. Wear has separate palette and geometry checks.
