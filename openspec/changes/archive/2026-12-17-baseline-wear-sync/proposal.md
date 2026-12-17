# Record wear sync behavior

## Why

Refresh watch state without concurrent writes, unbounded retries or workout data in change notifications. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of Wear OS synchronization in `wear-sync` and `wear-cache`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `wear-sync`: Refresh watch state without concurrent writes, unbounded retries or workout data in change notifications.
- `wear-cache`: Recover a display-only snapshot across watch process restarts and reject stale records.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
