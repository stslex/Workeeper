# workout-completion Specification

## Purpose

Finish a session consistently or discard it through a confirmed destructive action.

## Requirements

### Requirement: Finish prompt

Finish SHALL distinguish empty work from a session with logged sets and require a name for an unnamed workout.

#### Scenario: Nothing logged

- **WHEN** the user finishes an empty workout
- **THEN** the user can continue and the empty-workout discard action is available only for ad hoc workouts

#### Scenario: Missing name

- **WHEN** a required name contains only whitespace
- **THEN** confirmation is blocked with a name error

### Requirement: Atomic finish

A successful finish SHALL save the finish time, any supplied name, plan changes and invalid-set cleanup atomically and replace the live screen with history.

#### Scenario: Failure

- **WHEN** the finish transaction fails
- **THEN** partial changes roll back and the user sees failure

#### Scenario: Reusable training

- **WHEN** a Quick Start or Track Now session finishes successfully
- **THEN** the ad hoc training becomes a reusable template in the same transaction

#### Scenario: Failed graduation

- **WHEN** a write fails during graduation
- **THEN** the session remains active and the training retains its temporary status

#### Scenario: Concurrent disappearance

- **WHEN** the target session no longer exists
- **THEN** the user receives a missing-session error instead of success

### Requirement: Plan replacement

For each non-skipped exercise, completion SHALL use positive-repetition sets as the new plan when any exist and reuse the previous resolved plan otherwise.

#### Scenario: Shorter session

- **WHEN** the attached exercise has three planned sets and only one positive-rep performed set
- **THEN** the replacement plan contains that one set

#### Scenario: Skip

- **WHEN** a skipped exercise retains performed data
- **THEN** it contributes no plan update

#### Scenario: Detached exercise

- **WHEN** a one-off exercise has logged sets
- **THEN** its next plan belongs to the exercise instead of the template

### Requirement: Cancellation

Confirmed cancellation SHALL discard the session and clean up its temporary training when applicable.

#### Scenario: Template cancellation

- **WHEN** a workout from a reusable template is cancelled
- **THEN** the session goes away and the template remains
