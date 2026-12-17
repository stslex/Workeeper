# wear-controller Specification

## Purpose

Let the wearer inspect the current workout, edit numeric values and submit an eligible set.

## Requirements

### Requirement: Interactive state

The controller SHALL distinguish a usable target from loading, unavailable, stale and read-only states.

#### Scenario: No reachable phone

- **WHEN** a refresh cannot reach a phone and there is no usable snapshot
- **THEN** the watch offers retry

#### Scenario: Read-only display

- **WHEN** there is no valid mutation authority
- **THEN** cached content cannot authorize completion

### Requirement: Draft editing

Eligible numeric fields SHALL allow local step changes including rotary input and use the edited values for submission.

#### Scenario: Weightless exercise

- **WHEN** the current target has no weight field
- **THEN** the editor offers repetitions without a weight value

#### Scenario: Submit

- **WHEN** the user completes an eligible target
- **THEN** the submitted draft waits for a phone outcome
