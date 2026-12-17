# Spec Delta

## ADDED Requirements

### Requirement: Description limit

The exercise draft SHALL keep at most the first 2,000 UTF-16 code units of description input.

#### Scenario: Long exercise description

- **WHEN** a description contains 2,001 ASCII characters
- **THEN** only the first 2,000 remain in the draft
