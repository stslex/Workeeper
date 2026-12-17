# Proposal

## Why

The audit still has 94 partially verified scenarios. Nearby assertions can pass even when
the user loses a choice, an undo targets the wrong item or a delivery job runs twice.

## What Changes

- Revisit each partial scenario in the four evidence tables.
- Add executable checks for outcomes the repository can observe. Use real stores,
  platform hosts and persisted rows where those boundaries matter.
- Give manual and externally dependent scenarios repeatable acceptance steps. Keep any
  missing observations explicit.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

None. The change tests current contracts.

## Impact

Shared feature tests, Android and iOS verification, Wear protocol tests and offline
workflow fixtures. No production, release, storage or protocol changes.
