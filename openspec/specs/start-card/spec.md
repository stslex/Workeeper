# start-card Specification

## Purpose

Summarize weekly activity, inactivity and training opportunities on Home.

## Requirements

### Requirement: Activity modes

The card SHALL support a Monday-first week and calendar days since the last finished workout.

#### Scenario: Double session

- **WHEN** two workouts finish on the same day
- **THEN** the week counts both and marks that day once

#### Scenario: Midnight

- **WHEN** the last workout ended yesterday less than 24 hours ago
- **THEN** days since shows one

### Requirement: Suggestions

The card SHALL show up to three longest-idle tracked tags or a forgotten template with never-used templates taking priority.

#### Scenario: Forgotten template

- **WHEN** a populated template suggestion is activated
- **THEN** it enters normal conflict resolution without the picker

#### Scenario: No suggestion

- **WHEN** the forgotten mode has no eligible template
- **THEN** the start action opens the picker
