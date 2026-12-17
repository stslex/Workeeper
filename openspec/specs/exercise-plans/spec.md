# exercise-plans Specification

## Purpose

Resolve the initial sets for exercises in templates and ad hoc workouts.

## Requirements

### Requirement: Plan priority

An attached exercise SHALL use its template plan when present and fall back to its own plan only for missing values.

#### Scenario: Deliberately empty

- **WHEN** an attached row has an empty plan and the exercise has a default
- **THEN** the plan stays empty

#### Scenario: No plan value

- **WHEN** the template plan is absent
- **THEN** the exercise default supplies the initial sets if available

#### Scenario: One-off

- **WHEN** a workout exercise has no template row
- **THEN** initial live sets come from the exercise default if available without attaching a template row
