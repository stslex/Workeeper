# Spec Delta

## ADDED Requirements

### Requirement: Android graph identity

The Android application graph SHALL retain its own analytics holder across repeated lookups.

#### Scenario: Second graph

- **WHEN** two independently constructed application graphs each resolve their analytics holder
- **THEN** the two holders are distinct instances
