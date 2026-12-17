# Record plan editor behavior

## Why

Edit sets on a persisted plan and tell the originating screen when to reload. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of plan editing and resolution in `plan-editor` and `exercise-plans`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `plan-editor`: Edit sets on a persisted plan and tell the originating screen when to reload.
- `exercise-plans`: Resolve the initial sets for exercises in templates and ad hoc workouts.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
