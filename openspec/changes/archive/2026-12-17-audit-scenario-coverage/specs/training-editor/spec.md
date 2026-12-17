# Spec Delta

## ADDED Requirements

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
