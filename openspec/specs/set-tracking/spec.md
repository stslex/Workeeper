# set-tracking Specification

## Purpose

Enter, complete and correct individual sets without overwriting unrelated fields.

## Requirements

### Requirement: Visible values

Each position SHALL prefer performed data, then the current draft, then the plan, then an empty input.

#### Scenario: First edit

- **WHEN** the user changes reps on a planned set
- **THEN** weight and type are retained

#### Scenario: Additional row

- **WHEN** the user adds a set
- **THEN** it starts from the last known set or an empty row if none exists

### Requirement: Completion

Marking a set done SHALL require repetitions and replace a successful draft with its recorded values.

#### Scenario: Missing input

- **WHEN** the user tries to mark an unfilled row done
- **THEN** an error appears without a completed set

#### Scenario: Uncheck

- **WHEN** the user unchecks a completed row
- **THEN** its performed entry is removed and remaining draft or plan values can appear

### Requirement: Reset

Resetting an exercise SHALL require confirmation before clearing its logged sets.

#### Scenario: Dismiss

- **WHEN** the user dismisses reset
- **THEN** the performed sets remain

#### Scenario: Confirm

- **WHEN** the user confirms a successful reset
- **THEN** the exercise loses its performed sets

### Requirement: Draft recovery

Unchecking a completed set SHALL restore its logged values as an editable draft at that position.

#### Scenario: Edited planned set

- **WHEN** the user changes a planned set, marks it complete and then unchecks it
- **THEN** the values entered by the user remain available for editing

#### Scenario: Extra set

- **WHEN** a set added beyond the plan is completed and then unchecked
- **THEN** the extra position retains the logged values as a draft

### Requirement: Live row removal

Removing the last visible set SHALL leave at least one row and preserve the underlying plan during live editing.

#### Scenario: Only row

- **WHEN** one row is visible and removal is requested
- **THEN** the row remains and no deletion is requested

#### Scenario: Shorter visible list

- **WHEN** a planned row is removed while other rows remain
- **THEN** the visible list shortens and the plan remains unchanged until a later save or finish
