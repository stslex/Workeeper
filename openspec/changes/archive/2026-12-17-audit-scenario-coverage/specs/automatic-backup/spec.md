# Spec Delta

## ADDED Requirements

### Requirement: Worker lifetime

The worker SHALL acquire its generation lease at execution time and release it even when work throws.

#### Scenario: Scheduled but idle

- **WHEN** a worker is constructed without starting the backup
- **THEN** it holds no lease

#### Scenario: Unexpected failure

- **WHEN** an admitted worker throws while performing its work
- **THEN** the worker releases its lease
