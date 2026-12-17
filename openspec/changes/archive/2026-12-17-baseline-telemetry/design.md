# Evidence for diagnostics and performance

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Duplicate suppression, Platform sinks, Initial display, Trace separation. Keep proposed extensions outside the current contract.

## Decisions

Repeated errors can flood analytics while deduplication keys can contain sensitive context. Filtering must not turn local identity into a transmitted field.

## Evidence

- [core/core / EventsFilter.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/core/src/commonMain/kotlin/io/github/stslex/workeeper/core/core/logger/EventsFilter.kt)
- [core/core / LogTelemetrySinkTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/core/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/core/logger/LogTelemetrySinkTest.kt)
- [core/ui / StoreTelemetryRedactionTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreTelemetryRedactionTest.kt)
- [core/ui / PerformanceRecorder.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/androidMain/kotlin/io/github/stslex/workeeper/core/ui/mvi/performance/PerformanceRecorder.kt)
- [core/ui / FirebaseScreenRenderRecorder.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/androidMain/kotlin/io/github/stslex/workeeper/core/ui/mvi/performance/FirebaseScreenRenderRecorder.kt)
- [core/ui / AndroidPerformanceProviderTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/mvi/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/performance/AndroidPerformanceProviderTest.kt)
- [core/core / FirebaseAnalyticsHolder.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/core/src/iosMain/kotlin/io/github/stslex/workeeper/core/core/logger/FirebaseAnalyticsHolder.kt)
- [core/core / FirebaseCrashlyticsHolder.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/core/src/iosMain/kotlin/io/github/stslex/workeeper/core/core/logger/FirebaseCrashlyticsHolder.kt)
- [documentation/performance.md](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/documentation/performance.md)

## Risks / Trade-offs

No iOS analytics or crash transport is wired through these holders. Local trace starts alone cannot prove server receipt or release performance.
