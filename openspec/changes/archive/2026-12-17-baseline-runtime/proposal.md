# Record runtime behavior

## Why

Admit application work only against the serving generation and drain it before replacement. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of application lifecycle in `application-runtime` and `database-replacement`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `application-runtime`: Admit application work only against the serving generation and drain it before replacement.
- `database-replacement`: Preserve a recoverable database across an exclusive replacement transaction.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
