# Record kmp behavior

## Why

Maintain shared Kotlin code across Android and the arm64 Apple device and simulator targets. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of shared Kotlin and Compose libraries in `kmp-targets` and `kmp-ownership`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `kmp-targets`: Maintain shared Kotlin code across Android and the arm64 Apple device and simulator targets.
- `kmp-ownership`: Verify the source, dependency and resource boundaries of migrated modules.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
