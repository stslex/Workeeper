# wear-cache Specification

## Purpose

Recover a display-only snapshot across watch process restarts and reject stale records.

## Requirements

### Requirement: Cache admission

Only intact compatible records from the same boot younger than 24 hours SHALL provide a restored display.

#### Scenario: Restart

- **WHEN** a valid snapshot survives a process restart
- **THEN** content is read-only until fresh authority is issued

#### Scenario: Boundary

- **WHEN** the snapshot reaches 24 hours or the boot changes
- **THEN** the old payload is unavailable even if deletion fails

#### Scenario: No session

- **WHEN** the phone reports no active session
- **THEN** the no-session marker replaces active cached data
