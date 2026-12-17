# screen-state Specification

## Purpose

Use observable immutable state for durable screen choices and events for transient effects.

## Requirements

### Requirement: Update discipline

State transformations SHALL be free of external side effects. Mutually exclusive local modals SHALL have a single state owner.

#### Scenario: Switch dialogs

- **WHEN** the user opens confirmation from a sheet
- **THEN** one state transition replaces the sheet and cannot display both

### Requirement: Event delivery

Transient events SHALL have zero replay and support suspending delivery under active subscriber pressure.

#### Scenario: New collector

- **WHEN** a transient effect predates subscription
- **THEN** the effect is not replayed

#### Scenario: Full buffer

- **WHEN** an active subscriber is slow and immediate emission fails
- **THEN** the sender can await capacity instead of silently abandoning the event
