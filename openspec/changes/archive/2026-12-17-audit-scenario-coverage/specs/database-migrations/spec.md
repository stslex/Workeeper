# Spec Delta

## ADDED Requirements

### Requirement: Independent position repair

Schema 7 migration SHALL place duplicates above the previous maximum position of their own performed exercise.

#### Scenario: Sparse positions

- **WHEN** two performed exercises have colliding sets and different gaps in their positions
- **THEN** the additional positions start above each exercise's own maximum and every set survives
