# preferences Specification

## Purpose

Retain application choices across launches independently of workout records.

## Requirements

### Requirement: Initial values

Fresh common preferences SHALL resolve theme to SYSTEM, start mode to WEEK and both stored Home date bounds to absent.

#### Scenario: First read

- **WHEN** no preference was saved
- **THEN** system appearance and a weekly card are selected with no stored date range

### Requirement: Independent persistence

Writing one preference SHALL update its observers and preserve unrelated stored choices.

#### Scenario: Restart

- **WHEN** the user changes theme after selecting a start mode and reopens the app
- **THEN** both choices survive

#### Scenario: Single bound

- **WHEN** only an end date is written
- **THEN** the start date remains unset
