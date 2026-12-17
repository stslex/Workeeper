# Spec Delta

## ADDED Requirements

### Requirement: Ordinary disposal

Disposing an initialized Store SHALL end its own work without cancelling the serving application generation.

#### Scenario: Local jobs

- **WHEN** a screen is disposed while the app generation is still serving
- **THEN** the Store jobs are cancelled and the application generation stays active
