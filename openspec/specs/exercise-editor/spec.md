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

Switching to weightless SHALL require confirmation when the draft plan contains weights. A successful weightless save SHALL clear weights from both the default and every referencing template plan.

#### Scenario: Confirm

- **WHEN** the user accepts weight removal
- **THEN** the draft becomes weightless and its weights clear

#### Scenario: Dismiss

- **WHEN** the user dismisses the warning
- **THEN** both type and weights are preserved

#### Scenario: Weight in another template

- **WHEN** the exercise draft has no weights but a linked training does and the weightless save succeeds
- **THEN** the linked plan loses its weights even without a draft warning

#### Scenario: Cascade failure

- **WHEN** one linked plan cannot be updated during the weightless save
- **THEN** the transaction rolls back the exercise change and all plan updates

### Requirement: Draft lifetime

Back SHALL protect unsaved changes and respect an outstanding save.

#### Scenario: Discard existing edits

- **WHEN** the user confirms discard while editing a saved exercise
- **THEN** the read view regains the original plan including an absent plan

#### Scenario: Save pending

- **WHEN** the user tries to undo a removal during the write
- **THEN** the pending save keeps its original input

### Requirement: Description limit

The exercise draft SHALL keep at most the first 2,000 UTF-16 code units of description input.

#### Scenario: Long exercise description

- **WHEN** a description contains 2,001 ASCII characters
- **THEN** only the first 2,000 remain in the draft
