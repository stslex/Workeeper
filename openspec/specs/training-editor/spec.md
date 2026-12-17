# training-editor Specification

## Purpose

Build ordered training templates with per-exercise plans, descriptions and tags.

## Requirements

### Requirement: Minimum content

A template SHALL require a nonblank name and at least one exercise to save.

#### Scenario: No exercises

- **WHEN** the user saves a named empty template
- **THEN** the editor reports a save error

#### Scenario: Missing name

- **WHEN** the user submits a whitespace-only name
- **THEN** the name field reports an error

### Requirement: Card editing

The editor SHALL allow exercise selection, ordering, removal and undo within the draft.

#### Scenario: Plan removal

- **WHEN** the last set on a card is removed
- **THEN** the draft represents the plan as absent

#### Scenario: Discard

- **WHEN** the user confirms discard after reordering cards and editing sets
- **THEN** the original order and plans return

### Requirement: Save boundary

Saving SHALL protect the draft from concurrent cancellation and stale undo actions.

#### Scenario: Successful write

- **WHEN** an old exercise undo fires after saving
- **THEN** it cannot change the saved template

#### Scenario: Failed write

- **WHEN** a save fails with a removal pending
- **THEN** undo remains available for the draft
