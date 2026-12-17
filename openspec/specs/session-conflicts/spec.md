# session-conflicts Specification

## Purpose

Protect the current workout when another start request requires a user decision.

## Requirements

### Requirement: Conflict presentation

A different template or any Track Now request during an active workout SHALL require a choice and show the persisted progress.

#### Scenario: Unrelated template

- **WHEN** the requested template differs from the active one
- **THEN** the user sees active progress and can resume, discard and start, or dismiss

#### Scenario: Track Now during a workout

- **WHEN** the active session already includes the selected exercise
- **THEN** Track Now still asks for a decision

### Requirement: Conflict resolution

The selected outcome SHALL apply to the session identified by the conflict.

#### Scenario: Resume

- **WHEN** the user chooses resume
- **THEN** the original session reopens with its recorded work

#### Scenario: Replace

- **WHEN** the user confirms deletion and a new start
- **THEN** the active session is deleted before the requested workout starts

#### Scenario: Dismiss

- **WHEN** the user dismisses the conflict
- **THEN** the active session is preserved and no workout starts
