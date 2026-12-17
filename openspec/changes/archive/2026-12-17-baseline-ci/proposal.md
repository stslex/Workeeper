# Record ci behavior

## Why

Reject missing verification results and check Android, iOS and visual impact on pull requests. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of continuous integration in `pr-verification` and `ui-verification`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `pr-verification`: Reject missing verification results and check Android, iOS and visual impact on pull requests.
- `ui-verification`: Execute Android and installed iOS suites on their dedicated manual and release paths.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
