# mvi-lifecycle Specification

## Purpose

Control when a screen may process actions and how its effects are retired.

## Requirements

### Requirement: Admission

A Store SHALL process incoming actions only during its initialized lifetime and dispose idempotently on release or ViewModel clearance.

#### Scenario: After disposal

- **WHEN** a late action arrives
- **THEN** no handler runs for that action

#### Scenario: Repeated disposal

- **WHEN** the owner is cleared after explicit disposal
- **THEN** cleanup actions do not run twice

### Requirement: Job ownership

Feature jobs SHALL remain descendants of the serving generation and participate in its cancellation and join.

#### Scenario: Generation retirement

- **WHEN** a feature still has asynchronous work
- **THEN** the generation cannot finish joining while its descendant is still active

### Requirement: Ordinary disposal

Disposing an initialized Store SHALL end its own work without cancelling the serving application generation.

#### Scenario: Local jobs

- **WHEN** a screen is disposed while the app generation is still serving
- **THEN** the Store jobs are cancelled and the application generation stays active
