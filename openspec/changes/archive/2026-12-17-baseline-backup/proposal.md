# Record backup behavior

## Why

Authorize Android backup independently from profile enrichment and visible file export. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of Android Google Drive backup in `drive-auth` and `drive-backup`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `drive-auth`: Authorize Android backup independently from profile enrichment and visible file export.
- `drive-backup`: Capture and retrieve private SQLite snapshots in the signed-in user's Drive app-data area.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
