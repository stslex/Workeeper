# exercise-editor Specification

## Purpose

Maintain exercise identity, type, description and the reusable draft plan.

## Requirements

### Requirement: Name validation

Saving SHALL require a nonblank name and respect SQLite NOCASE uniqueness.

#### Scenario: Blank name

- **WHEN** a draft contains only whitespace in its name
- **THEN** the editor shows a name error without writing

#### Scenario: Collision

- **WHEN** an existing name conflicts with the draft
- **THEN** the editor keeps the draft for correction

### Requirement: Weight removal

Switching to weightless SHALL require confirmation when plan rows contain weights.

#### Scenario: Confirm

- **WHEN** the user accepts weight removal
- **THEN** the draft becomes weightless and its weights clear

#### Scenario: Dismiss

- **WHEN** the user dismisses the warning
- **THEN** both type and weights are preserved

### Requirement: Draft lifetime

Back SHALL protect unsaved changes and respect an outstanding save.

#### Scenario: Discard existing edits

- **WHEN** the user confirms discard while editing a saved exercise
- **THEN** the read view regains the original plan including an absent plan

#### Scenario: Save pending

- **WHEN** the user tries to undo a removal during the write
- **THEN** the pending save keeps its original input
