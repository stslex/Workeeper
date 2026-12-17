# Record workout start behavior

## Why

Open a workout from a template, an individual exercise or a blank start without losing an existing session. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of workout entry on Android and iOS in `workout-start` and `session-conflicts`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `workout-start`: Open a workout from a template, an individual exercise or a blank start without losing an existing session.
- `session-conflicts`: Protect the current workout when another start request requires a user decision.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
