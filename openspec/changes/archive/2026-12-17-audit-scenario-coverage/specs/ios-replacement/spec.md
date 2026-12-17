# Spec Delta

## ADDED Requirements

### Requirement: Undo admission

iOS SHALL reject obsolete undo choices and recheck storage after creating the validation copy before claiming the rollback.

#### Scenario: Delayed choice

- **WHEN** an earlier confirmation arrives after a newer undo has replaced its target
- **THEN** the obsolete request cannot consume the newer undo

#### Scenario: Capacity changes during validation

- **WHEN** storage falls below the required capacity after the validation copy is made
- **THEN** the rollback is refused before claiming the attempt and the existing application stays usable
