# Proposal

## Why

The audit identified 18 scenarios without checks. Several existing tests also stop short of
verifying what survives a failed save, a rollback or workout completion.

## What Changes

- Exercise published scenarios through the existing application, database and build interfaces.
- Strengthen selected partial checks for persistence, restore and workout completion.
- Update the scenario evidence tables with searchable assertions and any remaining limits.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

None. The change verifies the current requirements and leaves ownership intact.

## Impact

Tests cover shared Kotlin, Android host and iOS behavior, Gradle conventions and contributor
automation. Isolate workflow tests from credentials, caches and release branches. Keep application
code, storage formats, release policy and published APIs unchanged.
