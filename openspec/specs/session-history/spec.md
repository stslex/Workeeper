# session-history Specification

## Purpose

Browse finished workouts and correct recorded sets in an existing session.

## Requirements

### Requirement: Session access

Selecting a past workout SHALL open that session with exercises and sets and support retry on a failed load.

#### Scenario: From history

- **WHEN** the user selects a recent session on Home
- **THEN** the matching past session opens

#### Scenario: Retry

- **WHEN** loading failed and the user retries
- **THEN** the same session is requested again

### Requirement: Inline correction

Numeric edits SHALL debounce per set for 300 ms, require positive reps and accept a blank or nonnegative weight.

#### Scenario: Multiple edits

- **WHEN** several valid edits arrive inside the interval
- **THEN** only the latest value is submitted for that set

#### Scenario: Invalid follow-up

- **WHEN** an invalid edit arrives before submission
- **THEN** the previous pending write is cancelled

#### Scenario: Write failure

- **WHEN** persistence rejects an edit
- **THEN** the last saved set returns and the user sees a failure message

### Requirement: Structure and deletion

Past workouts SHALL support set reordering and type changes and require confirmation for session deletion.

#### Scenario: Reorder

- **WHEN** a set moves to a new position
- **THEN** the exercise reflects the new order

#### Scenario: Dismiss deletion

- **WHEN** the user cancels the confirmation
- **THEN** history retains the workout
