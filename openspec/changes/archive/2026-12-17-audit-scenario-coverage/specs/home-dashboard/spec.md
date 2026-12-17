# Spec Delta

## ADDED Requirements

### Requirement: Start mode selection

Opening the start mode sheet SHALL replace an open training picker. Selecting a mode SHALL close the sheet and persist the choice.

#### Scenario: Switch sheets

- **WHEN** the user opens mode selection while the training picker is visible
- **THEN** only the mode sheet remains open

#### Scenario: Choose mode

- **WHEN** the user chooses a new start card mode
- **THEN** the sheet closes and the corresponding preference is written
