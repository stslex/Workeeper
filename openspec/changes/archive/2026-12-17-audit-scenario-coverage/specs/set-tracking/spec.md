# Spec Delta

## ADDED Requirements

### Requirement: Draft recovery

Unchecking a completed set SHALL restore its logged values as an editable draft at that position.

#### Scenario: Edited planned set

- **WHEN** the user changes a planned set, marks it complete and then unchecks it
- **THEN** the values entered by the user remain available for editing

#### Scenario: Extra set

- **WHEN** a set added beyond the plan is completed and then unchecked
- **THEN** the extra position retains the logged values as a draft

### Requirement: Live row removal

Removing the last visible set SHALL leave at least one row and preserve the underlying plan during live editing.

#### Scenario: Only row

- **WHEN** one row is visible and removal is requested
- **THEN** the row remains and no deletion is requested

#### Scenario: Shorter visible list

- **WHEN** a planned row is removed while other rows remain
- **THEN** the visible list shortens and the plan remains unchanged until a later save or finish
