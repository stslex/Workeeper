# Spec Delta

## ADDED Requirements

### Requirement: Recovery confirmation ownership

Continue SHALL recheck the interrupted attempt after confirmation and abandon only the attempt the user reviewed.

#### Scenario: Changed recovery owner

- **WHEN** the interrupted attempt changes after the integrity check and before confirmation
- **THEN** the current attempt survives and the old confirmation cannot restart the app
