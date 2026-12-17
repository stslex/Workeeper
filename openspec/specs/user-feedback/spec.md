# user-feedback Specification

## Purpose

Deliver localized prompts, accessible actions and interaction feedback in shared screens.

## Requirements

### Requirement: Resource choice

Shared screens SHALL use localized strings and plurals with English fallback when a supported translation is unavailable.

#### Scenario: Language change

- **WHEN** the primary locale has a Russian translation for a prompt
- **THEN** the prompt uses the Russian resource

### Requirement: Action feedback

Selection, confirmation and undo SHALL preserve the action they describe across ordinary redraws.

#### Scenario: Long press

- **WHEN** the user enters library selection by long press
- **THEN** the entry feedback differs from toggling another item

#### Scenario: Undo action

- **WHEN** the user invokes a pending snackbar action
- **THEN** the associated undo runs for its target

### Requirement: Accessible controls

Text fields SHALL expose their labels and current errors. Reorderable items SHALL offer only available move actions.

#### Scenario: Corrected field

- **WHEN** a validation error clears
- **THEN** the field loses its error property while retaining its label

#### Scenario: List boundary

- **WHEN** the first of several items is focused
- **THEN** Move down is available and Move up is absent

### Requirement: Snackbar completion

An undo snackbar SHALL run its dismissal callback on timeout and avoid running that callback after the user takes the action.

#### Scenario: Timeout without a choice

- **WHEN** a snackbar reaches its timeout without an action
- **THEN** the dismissal callback runs once and the action callback does not run
