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

### Requirement: Selection after refresh

A new outline for the same workout SHALL preserve a selected open or blocked set and find a new target when the selected one is no longer available.

#### Scenario: Phone completed the selected set

- **WHEN** the updated exercise still has incomplete sets but the phone completed the selected set
- **THEN** the first incomplete position on that exercise becomes the target

#### Scenario: Exercise no longer eligible

- **WHEN** the selected exercise disappears, is skipped or is finished
- **THEN** selection follows the workout's default target rule

### Requirement: Draft lifetime

An unsent watch draft SHALL survive a compatible refresh and clear when its source changes. The display cache SHALL retain canonical phone values.

#### Scenario: New source

- **WHEN** a draft exists and a handshake supplies an incompatible source
- **THEN** the editor stops displaying the old draft

#### Scenario: Unsaved weight

- **WHEN** the wearer clears the weight without submitting it
- **THEN** the visible draft has no weight and storage retains the phone's value
