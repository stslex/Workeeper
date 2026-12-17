# Spec Delta

## ADDED Requirements

### Requirement: Snackbar completion

An undo snackbar SHALL run its dismissal callback on timeout and avoid running that callback after the user takes the action.

#### Scenario: Timeout without a choice

- **WHEN** a snackbar reaches its timeout without an action
- **THEN** the dismissal callback runs once and the action callback does not run
