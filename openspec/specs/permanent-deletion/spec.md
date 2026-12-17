# permanent-deletion Specification

## Purpose

Require explicit intent and respect the distinct deletion windows of each surface.

## Requirements

### Requirement: Exercise detail

Exercise detail SHALL offer permanent deletion only without finished-session history or active template references and defer the write during undo.

#### Scenario: Reconsider

- **WHEN** the user undoes a confirmed deletion before commitment
- **THEN** the stored exercise remains

#### Scenario: Protected exercise

- **WHEN** a finished session references the exercise
- **THEN** the detail delete action is unavailable

### Requirement: Training detail

Permanent deletion from training detail SHALL require no active session for the template and no finished history.

#### Scenario: Confirm deletion

- **WHEN** the user confirms deletion of an eligible template
- **THEN** the deletion proceeds without a deferred undo window

### Requirement: Archive confirmation

The archive SHALL request confirmation for a specific target with impact information and apply an accepted deletion without the detail undo delay.

#### Scenario: Dismiss

- **WHEN** the warning is dismissed
- **THEN** the target remains archived

#### Scenario: Confirm

- **WHEN** the user confirms a valid target and removal succeeds
- **THEN** the target disappears permanently
