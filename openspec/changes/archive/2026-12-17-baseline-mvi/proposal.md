# Record mvi behavior

## Why

Control when a screen may process actions and how its effects are retired. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of state and event processing in `mvi-lifecycle` and `screen-state`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `mvi-lifecycle`: Control when a screen may process actions and how its effects are retired.
- `screen-state`: Use observable immutable state for durable screen choices and events for transient effects.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
