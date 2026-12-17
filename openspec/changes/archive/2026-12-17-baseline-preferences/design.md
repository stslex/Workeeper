# Evidence for preference persistence

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Initial values, Independent persistence. Keep proposed extensions outside the current contract.

## Decisions

Appearance and Home settings must survive an ordinary restart independently of workout history. Recovery metadata has a different lifetime and owner.

## Evidence

- [core/data / CommonDataStoreImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/dataStore/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/dataStore/store/CommonDataStoreImpl.kt)
- [core/data / CommonDataStorePersistenceTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/dataStore/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/dataStore/store/CommonDataStorePersistenceTest.kt)
- [app/app / AppScopeDataStoreSingletonTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/androidTest/kotlin/io/github/stslex/workeeper/app/AppScopeDataStoreSingletonTest.kt)
- [core/data / AndroidDataStorePathResolverTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/dataStore/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/dataStore/core/AndroidDataStorePathResolverTest.kt)
- [core/data / PreferencesRestoreJournal.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/dataStore/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/dataStore/restore/PreferencesRestoreJournal.kt)

## Risks / Trade-offs

An unset date is distinct from epoch zero. A stored range does not imply a date-picker is currently exposed on Home.
