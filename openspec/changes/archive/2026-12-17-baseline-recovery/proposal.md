# Record recovery behavior

## Why

Restore the latest compatible backup and keep one opportunity to undo a completed restore. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of Android restore and recovery in `backup-restore` and `restore-recovery`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `backup-restore`: Restore the latest compatible backup and keep one opportunity to undo a completed restore.
- `restore-recovery`: Resolve interrupted database work before opening Android application features.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
