# Evidence for Wear OS presentation

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Interactive state, Draft editing, Tile refresh, Ambient safety, Ongoing access. Keep proposed extensions outside the current contract.

## Decisions

The watch has several surfaces with different freshness and interaction rights. The presence of a protocol operation does not guarantee a corresponding controller button.

## Evidence

- [app/wear / WearStore.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/mvi/store/WearStore.kt)
- [app/wear / WearControllerScreen.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/ui/WearControllerScreen.kt)
- [app/wear / WearControllerScreenTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/androidTest/kotlin/io/github/stslex/workeeper/wear/ui/WearControllerScreenTest.kt)
- [app/wear / WearStoreActionRegistryTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/mvi/WearStoreActionRegistryTest.kt)
- [app/wear / WearAmbientProvider.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/ambient/WearAmbientProvider.kt)
- [app/wear / WearAmbientControllerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/ambient/WearAmbientControllerTest.kt)
- [app/wear / WatchOngoingCoordinatorTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/ongoing/WatchOngoingCoordinatorTest.kt)
- [app/wear / WatchTileCoordinator.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/tile/WatchTileCoordinator.kt)
- [app/wear / WorkoutTileFreshnessTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/tile/WorkoutTileFreshnessTest.kt)
- [app/wear / WearRotaryDraftTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/ui/WearRotaryDraftTest.kt)

## Risks / Trade-offs

The phase 2 list design goes beyond the current controller. Skip and return exist in the protocol and runtime. The current Store exposes no user-facing exercise selection or skip control.
