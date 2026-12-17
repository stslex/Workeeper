# Evidence for exercise progress

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Eligible efforts, Ranking, Scope, Session aggregation, Metrics. Keep proposed extensions outside the current contract.

## Decisions

The record rule is shared by historical results and the live comparison. Chart grouping by calendar day would merge distinct workouts and lose evidence of progress.

## Evidence

- [core/data / SessionDao.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/database/session/SessionDao.kt)
- [core/data / PrComparator.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/core/data/exercise/sets/PrComparator.kt)
- [core/data / PrRuleParityTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/exercise/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/exercise/personal_record/PrRuleParityTest.kt)
- [core/data / SessionDaoPersonalRecordTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/data/database/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/data/database/session/SessionDaoPersonalRecordTest.kt)
- [feature/exercise-chart / ChartFolder.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise-chart/src/commonMain/kotlin/io/github/stslex/workeeper/feature/exercise_chart/domain/ChartFolder.kt)
- [feature/exercise-chart / ChartFolderTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise-chart/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise_chart/domain/ChartFolderTest.kt)
- [feature/exercise-chart / ChartContentResolutionTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise-chart/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise_chart/mvi/store/ChartContentResolutionTest.kt)
- [feature/exercise-chart / ChartFolderPrRuleParityTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise-chart/src/androidHostTest/kotlin/io/github/stslex/workeeper/feature/exercise_chart/domain/ChartFolderPrRuleParityTest.kt)
- [feature/exercise-chart / CommonHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise-chart/src/commonMain/kotlin/io/github/stslex/workeeper/feature/exercise_chart/mvi/handler/CommonHandler.kt)

## Risks / Trade-offs

Chart input counts include unplottable sets. The record query has no skip filter. Check skipped exercises retaining recorded sets separately from the live finish summary.
