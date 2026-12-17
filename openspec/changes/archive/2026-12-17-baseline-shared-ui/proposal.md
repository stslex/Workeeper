# Record shared ui behavior

## Why

Navigate among typed destinations while retaining screen state and delivering results once. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of shared UI behavior in `navigation` and `app-dialogs` and `user-feedback`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `navigation`: Navigate among typed destinations while retaining screen state and delivering results once.
- `app-dialogs`: Present persisted recovery messages above navigation without consuming a newer attempt.
- `user-feedback`: Deliver localized prompts, accessible actions and interaction feedback in shared screens.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
