# Evidence for Wear OS synchronization

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Pairing, Retry budget, Change signals, Cache admission. Keep proposed extensions outside the current contract.

## Decisions

A cached snapshot supports display after process death. It cannot safely recreate the phone's authority to accept mutations.

## Evidence

- [app/wear / WatchTransportCoordinator.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportCoordinator.kt)
- [app/wear / TransportConstants.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/transport/TransportConstants.kt)
- [feature/wear-bridge / PhoneChangeNotifier.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/wear-bridge/src/main/kotlin/io/github/stslex/workeeper/feature/wear_bridge/transport/PhoneChangeNotifier.kt)
- [app/wear / WatchSnapshotCache.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/main/kotlin/io/github/stslex/workeeper/wear/cache/WatchSnapshotCache.kt)
- [app/wear / WatchTransportCoordinatorTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/transport/WatchTransportCoordinatorTest.kt)
- [app/wear / WatchSnapshotCacheTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/cache/WatchSnapshotCacheTest.kt)
- [feature/wear-bridge / PhoneChangeNotifierTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/wear-bridge/src/test/kotlin/io/github/stslex/workeeper/feature/wear_bridge/transport/PhoneChangeNotifierTest.kt)
- [app/wear / WatchWorkoutReducerCommandTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/wear/src/test/kotlin/io/github/stslex/workeeper/wear/state/WatchWorkoutReducerCommandTest.kt)

## Risks / Trade-offs

Timeouts and budgets are policy constants for internal testing. They are not measured round-trip performance or a physical-device guarantee.
