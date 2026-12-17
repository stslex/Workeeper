# Record dependency injection behavior

## Why

Construct scoped dependencies for an app generation and retain each Store under its own entry. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of Metro graph lifetime in `dependency-injection`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `dependency-injection`: Construct scoped dependencies for an app generation and retain each Store under its own entry.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
