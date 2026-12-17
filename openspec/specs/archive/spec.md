# archive Specification

## Purpose

Retire and restore exercise or training templates without confusing removal with deletion.

## Requirements

### Requirement: Archive eligibility

An exercise referenced by an active template and a template with an active session SHALL be protected against archival.

#### Scenario: Linked exercise

- **WHEN** the user tries to archive an exercise still in an active template
- **THEN** the user sees the blocking relationship and the exercise stays active

### Requirement: Restore

The archive SHALL separate exercises from trainings and allow undo of a successful restore.

#### Scenario: Restore item

- **WHEN** the user restores an archived template
- **THEN** it returns to the active list with an undo opportunity

#### Scenario: Undo

- **WHEN** the user selects undo
- **THEN** the item returns to the archive
