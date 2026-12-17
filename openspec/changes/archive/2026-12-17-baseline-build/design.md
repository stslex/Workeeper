# Evidence for Android and Wear packaging

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Variant identity, Version partition, Build type. Keep proposed extensions outside the current contract.

## Decisions

The phone and its companion need matching application identity to communicate. Their uploaded version codes must occupy separate ranges within the same listing.

## Evidence

- [build-logic/convention / ConfigureApplication.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/main/kotlin/io/github/stslex/workeeper/ConfigureApplication.kt)
- [build-logic/convention / ConfigureWearApplication.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/main/kotlin/io/github/stslex/workeeper/ConfigureWearApplication.kt)
- [build-logic/convention / WearApplicationConventionPlugin.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/build-logic/convention/src/main/kotlin/WearApplicationConventionPlugin.kt)
- [gradle/libs.versions.toml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/gradle/libs.versions.toml)
- [.github/scripts/assert_play_bundle.py](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/scripts/assert_play_bundle.py)
- [app/wear / ReleaseRuntimeBoundaryTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/testRelease/kotlin/io/github/stslex/workeeper/wear/runtime/ReleaseRuntimeBoundaryTest.kt)

## Risks / Trade-offs

Bundle inspection verifies identity. It cannot prove successful Play publication or a live paired connection.
