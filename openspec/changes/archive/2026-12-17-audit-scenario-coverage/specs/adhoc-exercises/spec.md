# Spec Delta

## ADDED Requirements

### Requirement: Inline creation suggestions

The picker SHALL suppress the creation action for a case-insensitive exact match and offer creation for a nonblank partial match without an exact match.

#### Scenario: Existing name

- **WHEN** the query differs only in case from a returned name
- **THEN** the picker offers the existing item without a create action

#### Scenario: New name

- **WHEN** results contain only partial matches for a new name
- **THEN** the user can still create an exercise with that name
