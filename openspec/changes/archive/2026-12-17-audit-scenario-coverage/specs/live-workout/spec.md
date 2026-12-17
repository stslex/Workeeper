# Spec Delta

## ADDED Requirements

### Requirement: Concurrent skip requests

A phone menu action SHALL preserve its original skip or return intent when an external write arrives before the tap.

#### Scenario: Already skipped on the watch

- **WHEN** the phone still offers Skip after the watch has skipped the exercise
- **THEN** choosing Skip leaves the exercise skipped without another write
