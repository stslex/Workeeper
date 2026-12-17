# Record static analysis behavior

## Why

Apply architecture and Android lint checks consistently without rewriting files during verification. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of static checks and local hooks in `static-analysis`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `static-analysis`: Apply architecture and Android lint checks consistently without rewriting files during verification.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
