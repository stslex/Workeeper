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
