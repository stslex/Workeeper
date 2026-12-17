# Spec Delta

## ADDED Requirements

### Requirement: Rejected replacement

When a duplicate name prevents saving a replacement, the editor SHALL discard only a file marked as a disposable candidate and keep the edit available for correction.

#### Scenario: Private candidate

- **WHEN** a new image is stored separately and saving the exercise then fails on a duplicate name
- **THEN** the private candidate is deleted and the editor keeps the previous reference and pending pick
