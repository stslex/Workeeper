# Record testing behavior

## Why

Verify actual test execution, required identities and negative controls for local and hosted checks. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of verification evidence in `test-evidence` and `platform-verification`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `test-evidence`: Verify actual test execution, required identities and negative controls for local and hosted checks.
- `platform-verification`: Distinguish platform builds, runtime tests, installed-app behavior and visual evidence.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
