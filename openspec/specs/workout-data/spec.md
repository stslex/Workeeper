# workout-data Specification

## Purpose

Keep reusable plans, historical sessions and their ordered sets consistent.

## Requirements

### Requirement: Session ownership

A session SHALL reference its training. Performed exercises SHALL belong to a session and recorded sets to a performed exercise.

#### Scenario: Remove a session

- **WHEN** a session row is deleted
- **THEN** its performed rows and their sets are deleted with it

#### Scenario: Remove a training row

- **WHEN** a training row is physically deleted
- **THEN** its dependent sessions are removed

### Requirement: Exercise identity

An exercise name SHALL be unique under SQLite NOCASE comparison across archived and active records. Direct deletion SHALL respect performed references.

#### Scenario: Reuse an archived name

- **WHEN** a new exercise uses an archived name differing only in ASCII case
- **THEN** the conflicting insert is refused

#### Scenario: Referenced exercise

- **WHEN** a direct delete leaves a performed reference
- **THEN** the database rejects it

### Requirement: Template membership

Each exercise SHALL appear at most once in a template and an existing association SHALL protect the exercise from direct deletion.

#### Scenario: Duplicate addition

- **WHEN** a second association for the same pair would survive
- **THEN** the database refuses the duplicate state

### Requirement: Set address

A performed exercise SHALL have at most one stored set at a given position.

#### Scenario: Duplicate target

- **WHEN** a write would leave two rows at one position within a performed exercise
- **THEN** the duplicate state cannot be committed
