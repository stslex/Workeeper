# plan-editor Specification

## Purpose

Edit sets on a persisted plan and tell the originating screen when to reload.

## Requirements

### Requirement: Set editing

A user SHALL be able to add and remove sets, edit weight and repetitions and change set type.

#### Scenario: Type warning

- **WHEN** an exercise-mode weighted draft containing weights is switched to weightless
- **THEN** confirmation is required before clearing those values

#### Scenario: Non-destructive switch

- **WHEN** a weightless plan in exercise mode is switched to weighted
- **THEN** the editor switches without a destructive warning

### Requirement: Type control

The editor SHALL withhold exercise type changes in performed-exercise mode.

#### Scenario: Live workout

- **WHEN** the plan belongs to a performed exercise
- **THEN** only set editing is available

### Requirement: Leaving the editor

The editor SHALL handle the current dialog before navigating and return a positive result only after saving.

#### Scenario: Back while confirming

- **WHEN** the user presses back with a type warning visible
- **THEN** the dialog closes and editing continues

#### Scenario: Discard

- **WHEN** the user confirms leaving a dirty plan
- **THEN** the caller receives no save result

#### Scenario: Save

- **WHEN** persistence succeeds
- **THEN** the editor returns a saved result to the caller
