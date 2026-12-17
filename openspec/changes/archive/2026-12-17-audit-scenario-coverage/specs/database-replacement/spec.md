# Spec Delta

## ADDED Requirements

### Requirement: Replacement lifetime on Android

After submission, an Android restore SHALL finish its transaction from a privately staged source independently of the requesting coroutine.

#### Scenario: Caller cancellation

- **WHEN** the caller is cancelled and deletes its temporary file after submission, with no other failure
- **THEN** the accepted transaction can still commit the staged data
