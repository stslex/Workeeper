# Audit Workeeper scenario coverage

## Why

The initial catalog identifies test suites at subsystem level. Reviewers need to know which
individual outcomes those suites actually assert and which existing behaviors the import missed.

## What Changes

- Record behavior found by tracing production paths back to the current contracts.
- Map each scenario to a direct check, partial or manual evidence, or a specific gap.
- Extend the OpenSpec check to reject stale entries and missing evidence references.
- Keep the original import intact and document unresolved discrepancies separately.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `exercise-library`: Empty selection results.
- `training-library`: Empty selection results.
- `exercise-editor`: Description limit.
- `training-editor`: Description limit, Undo across card removal, Atomic template write.
- `tags`: Training tag cleanup.
- `exercise-images`: Rejected replacement.
- `image-viewer`: Double tap zoom.
- `set-tracking`: Draft recovery, Live row removal.
- `adhoc-exercises`: Inline creation suggestions.
- `session-history`: Exercise expansion.
- `exercise-charts`: Chart response ownership.
- `home-dashboard`: Start mode selection.
- `navigation`: Pending result lifetime.
- `app-dialogs`: Unknown restore reason.
- `user-feedback`: Snackbar completion.
- `live-workout`: Concurrent skip requests.
- `database-migrations`: Independent position repair.
- `database-replacement`: Replacement lifetime on Android.
- `drive-auth`: Incremental authorization.
- `automatic-backup`: Worker lifetime.
- `drive-export`: Export consent, Cleanup without creation.
- `restore-recovery`: Rollback ownership, Legacy undo adoption.
- `android-host`: Recovery confirmation ownership.
- `ios-replacement`: Undo admission.
- `wear-controller`: Selection after refresh, Draft lifetime.
- `wear-mutations`: Durable replay.
- `wear-sync`: Refresh limits, Change recipients.
- `mvi-lifecycle`: Ordinary disposal.
- `dependency-injection`: Android graph identity.
- `kmp-targets`: Native target inventory.
- `kmp-ownership`: Protected resource content.
- `static-analysis`: Preview contracts.
- `android-build`: Manifest checks for paired releases.
- `pr-verification`: Mockup negative control.
- `change-management`: Scenario evidence inventory.

## Impact

Only requirements, documentation and the OpenSpec check change. Mobile clients, storage,
wire compatibility, runtime tests and release workflows are unaffected. A renamed test or
scenario can require an update to its matrix row in the same PR.
