# Spec Delta

## ADDED Requirements

### Requirement: Unknown restore reason

The dialog resolver SHALL surface a pending restore failure even when its reason cannot be read.

#### Scenario: Unrecognized reason

- **WHEN** the persisted reason has an unknown name
- **THEN** the failure appears with the generic unknown reason
