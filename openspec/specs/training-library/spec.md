# training-library Specification

## Purpose

Browse active training templates and archive selections while protecting active workouts.

## Requirements

### Requirement: Template visibility

The library SHALL exclude archived and ad hoc templates and distinguish empty results from loading errors.

#### Scenario: Empty catalog

- **WHEN** there are no reusable templates and loading succeeded
- **THEN** the user can create a template

#### Scenario: Filtered catalog

- **WHEN** tags exclude all rows
- **THEN** the user can clear the filter

### Requirement: Batch archive

The selection action SHALL require confirmation and preserve the template of an active session.

#### Scenario: Selection

- **WHEN** the user long presses a template then taps another
- **THEN** the selection includes both templates

#### Scenario: Protected template

- **WHEN** a confirmed selection includes the active workout template
- **THEN** eligible templates are archived and the active one remains

#### Scenario: Dismiss

- **WHEN** the user cancels confirmation
- **THEN** no templates are archived
