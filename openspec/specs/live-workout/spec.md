# live-workout Specification

## Purpose

Run, leave and resume an active session while keeping exercise progress intact.

## Requirements

### Requirement: Session loading

Live workout SHALL load the requested session and distinguish a failed or missing load from a valid blank workout.

#### Scenario: Missing session

- **WHEN** the requested session has disappeared
- **THEN** the user sees failure feedback and leaves the failed screen

### Requirement: Back handling

Back SHALL dismiss an active picker, empty-finish prompt or submit a trimmed nonblank name edit before leaving the workout.

#### Scenario: Picker open

- **WHEN** Back is pressed while choosing exercises
- **THEN** the picker closes and the workout remains visible

#### Scenario: Leave

- **WHEN** the user backs out of an unobstructed workout
- **THEN** the session remains available to resume

### Requirement: Exercise status

Skipping SHALL preserve logged sets and allow the exercise to return. Expanding a card SHALL leave other cards unchanged.

#### Scenario: Return from skip

- **WHEN** a partially logged exercise is skipped and returned
- **THEN** its recorded sets remain visible

#### Scenario: Completed card

- **WHEN** the user expands a completed exercise
- **THEN** the details appear without changing completion

### Requirement: Completion positions

A non-skipped exercise SHALL be done only if its expected positions are nonempty and all are marked done. Expected positions include planned and performed positions plus visible positions during live editing.

#### Scenario: Extra draft

- **WHEN** a new visible set remains unlogged
- **THEN** the exercise stays incomplete

#### Scenario: Reload

- **WHEN** only a transient extra draft prevented completion
- **THEN** reloading evaluates the persisted and planned positions without the draft

### Requirement: External edits

The session SHALL reconcile matching watch writes received during loading and pending removal.

#### Scenario: Concurrent load

- **WHEN** a matching external update arrives before the initial read completes
- **THEN** the loaded view incorporates the update in arrival order

#### Scenario: Undo after external write

- **WHEN** a temporarily removed exercise receives an update before undo
- **THEN** restoration includes the update

### Requirement: Concurrent skip requests

A phone menu action SHALL preserve its original skip or return intent when an external write arrives before the tap.

#### Scenario: Already skipped on the watch

- **WHEN** the phone still offers Skip after the watch has skipped the exercise
- **THEN** choosing Skip leaves the exercise skipped without another write
