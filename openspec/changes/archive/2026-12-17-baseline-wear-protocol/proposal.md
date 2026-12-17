# Record wear protocol behavior

## Why

Exchange bounded active-workout outlines and commands between Android phone and Wear OS. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of phone and watch interoperability in `wear-protocol` and `wear-mutations`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `wear-protocol`: Exchange bounded active-workout outlines and commands between Android phone and Wear OS.
- `wear-mutations`: Protect the phone's authoritative workout against stale or duplicate watch commands.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
