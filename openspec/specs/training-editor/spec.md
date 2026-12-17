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

### Requirement: Description limit

The training draft SHALL keep at most the first 2,000 UTF-16 code units of description input.

#### Scenario: Long training description

- **WHEN** a description contains 2,001 ASCII characters
- **THEN** only the first 2,000 remain in the draft

### Requirement: Undo across card removal

A set undo for a removed card SHALL wait for restoration of that card and expire if the user instead adds the exercise again from the picker.

#### Scenario: Restore removed card

- **WHEN** the user undoes a set removal while its card is absent and then undoes the card removal
- **THEN** the restored card contains the recovered set

#### Scenario: Add a fresh card

- **WHEN** the user picks the same exercise again while a set undo awaits its removed card
- **THEN** the new card does not inherit the pending set restoration

### Requirement: Atomic template write

Saving a template SHALL persist its training, exercise links and plans in one transaction.

#### Scenario: Plan write fails

- **WHEN** inserting a plan fails during creation
- **THEN** the database retains neither the new training nor its exercise links
