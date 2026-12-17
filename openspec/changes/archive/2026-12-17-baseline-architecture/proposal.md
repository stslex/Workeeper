# Record architecture behavior

## Why

Keep user interface, domain operations and persistence independently replaceable. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of module and navigation boundaries in `feature-boundaries` and `navigation-ownership`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `feature-boundaries`: Keep user interface, domain operations and persistence independently replaceable.
- `navigation-ownership`: Keep navigation decisions in feature handlers and execute them only under the current UI owner.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
