# Spec Delta

## ADDED Requirements

### Requirement: Training tag cleanup

Saving a training through the template editor SHALL prune tags that lose their last link while retaining tags used by exercises.

#### Scenario: Shared tag after editing

- **WHEN** a training removes both its private tag and a tag also assigned to an exercise
- **THEN** the private tag disappears and the shared tag remains available
