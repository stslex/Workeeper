# Spec Delta

## ADDED Requirements

### Requirement: Rollback ownership

Android recovery SHALL clear an active undo only when it matches the rollback source and report compensation for a failed restore separately from a user undo.

#### Scenario: Independent undo

- **WHEN** a committed compensation is finalized while an unrelated undo is active
- **THEN** the unrelated undo remains available and the coordinator attempts to delete only the compensation source

### Requirement: Legacy undo adoption

Android recovery SHALL require a legacy restore marker or explicit availability metadata before adopting a pre-restore file.

#### Scenario: Unowned file

- **WHEN** only the old database copy exists without a marker or availability metadata
- **THEN** the file alone does not establish an active undo
