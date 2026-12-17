# Spec Delta

## ADDED Requirements

### Requirement: Mockup negative control

The known negative SHALL reproduce the specific zero-width navigation failure before its nonzero exit is accepted.

#### Scenario: Unrelated failure

- **WHEN** the negative exits unsuccessfully without measuring the zero-width pill
- **THEN** the workflow rejects the control
