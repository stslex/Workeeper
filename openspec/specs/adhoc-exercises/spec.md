# adhoc-exercises Specification

## Purpose

Add exercises during training and distinguish one-off work from reusable template changes.

## Requirements

### Requirement: Picker safety

The picker SHALL guard concurrent addition and finishing and reject blank new names.

#### Scenario: Duplicate tap

- **WHEN** an addition is already in flight
- **THEN** a second selection starts no additional insertion

#### Scenario: Blank creation

- **WHEN** the proposed name is whitespace
- **THEN** no new exercise is created

### Requirement: Attachment and lifetime

An exercise added during training SHALL support one-off use and newly created temporary exercise records SHALL graduate on successful completion when retained.

#### Scenario: Detach

- **WHEN** a user in a template workout switches an exercise added mid-session to one-off
- **THEN** it remains in the session without the template attachment

#### Scenario: Finish with a new exercise

- **WHEN** the user successfully finishes with a new temporary exercise
- **THEN** it becomes available in the regular exercise library

### Requirement: Deferred removal

Removing an exercise SHALL allow undo before committing deletion.

#### Scenario: Undo

- **WHEN** the user undoes in time
- **THEN** the exercise returns without a database delete

#### Scenario: Timeout

- **WHEN** the undo interval expires
- **THEN** the pending removal is committed

### Requirement: Inline creation suggestions

The picker SHALL suppress the creation action for a case-insensitive exact match and offer creation for a nonblank partial match without an exact match.

#### Scenario: Existing name

- **WHEN** the query differs only in case from a returned name
- **THEN** the picker offers the existing item without a create action

#### Scenario: New name

- **WHEN** results contain only partial matches for a new name
- **THEN** the user can still create an exercise with that name
