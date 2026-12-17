# Evidence for phone and watch interoperability

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Wire limits, Default target, Command values, Identity and replay. Keep proposed extensions outside the current contract.

## Decisions

Transport path version and wire schema evolve independently. Both peers must agree on eligibility, payload limits and the exact operation being replayed.

## Evidence

- [core/wear-protocol / WearProtocol.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/wear-protocol/src/main/kotlin/io/github/stslex/workeeper/core/wear/protocol/WearProtocol.kt)
- [core/wear-protocol / WearProtocolCodec.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/wear-protocol/src/main/kotlin/io/github/stslex/workeeper/core/wear/protocol/WearProtocolCodec.kt)
- [core/wear-protocol / WireModels.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/wear-protocol/src/main/kotlin/io/github/stslex/workeeper/core/wear/protocol/WireModels.kt)
- [core/wear-protocol / OutlineBudget.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/wear-protocol/src/main/kotlin/io/github/stslex/workeeper/core/wear/protocol/OutlineBudget.kt)
- [core/wear-protocol / OutlineBudgetTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/wear-protocol/src/test/kotlin/io/github/stslex/workeeper/core/wear/protocol/OutlineBudgetTest.kt)
- [core/wear-protocol / OutlineRules.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/wear-protocol/src/main/kotlin/io/github/stslex/workeeper/core/wear/protocol/OutlineRules.kt)
- [core/wear-protocol / OutlineRulesTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/wear-protocol/src/test/kotlin/io/github/stslex/workeeper/core/wear/protocol/OutlineRulesTest.kt)
- [core/wear-protocol / CommandValidation.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/wear-protocol/src/main/kotlin/io/github/stslex/workeeper/core/wear/protocol/CommandValidation.kt)
- [core/wear-protocol / CommandValidationTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/wear-protocol/src/test/kotlin/io/github/stslex/workeeper/core/wear/protocol/CommandValidationTest.kt)
- [core/wear-protocol / WearProtocolCodecTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/wear-protocol/src/test/kotlin/io/github/stslex/workeeper/core/wear/protocol/WearProtocolCodecTest.kt)
- [feature/wear-bridge / PhoneWorkoutBridgeImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/wear-bridge/src/main/kotlin/io/github/stslex/workeeper/feature/wear_bridge/PhoneWorkoutBridgeImpl.kt)
- [feature/wear-bridge / PhoneWorkoutBridgeImplTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/wear-bridge/src/test/kotlin/io/github/stslex/workeeper/feature/wear_bridge/PhoneWorkoutBridgeImplTest.kt)

## Risks / Trade-offs

Wire support for skipping an exercise is broader than the exposed controller. Protocol tests do not constitute a real paired-device run.
