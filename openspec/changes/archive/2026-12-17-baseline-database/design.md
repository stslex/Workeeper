# Evidence for local storage and migration

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Supported paths, Temporary records, Target reconciliation. Keep proposed extensions outside the current contract.

## Decisions

A schema version alone cannot prove that a backup can be opened. Restore admission and database creation depend on the same migration graph.

## Evidence

- [core/data / MigrationsRegistry.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/migration/MigrationsRegistry.kt)
- [core/data / Migration6.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/migration/Migration6.kt)
- [core/data / Migration7.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/migration/Migration7.kt)
- [core/data / MigrationGraph.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/migration/MigrationGraph.kt)
- [core/data / MigrationGraphTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/migration/MigrationGraphTest.kt)
- [core/data / MigrationsRegistryTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/migration/MigrationsRegistryTest.kt)
- [core/data / Migration7ReconciliationTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/migration/Migration7ReconciliationTest.kt)
- [core/data / AppDatabaseMigrationTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/androidDeviceTest/kotlin/io/github/stslex/workeeper/core/data/database/AppDatabaseMigrationTest.kt)

## Risks / Trade-offs

Exported older schemas preserve history. Their existence does not guarantee an upgrade path from versions one through four.
