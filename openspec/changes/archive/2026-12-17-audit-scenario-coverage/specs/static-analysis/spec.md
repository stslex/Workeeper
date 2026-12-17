# Spec Delta

## ADDED Requirements

### Requirement: Preview contracts

A checked preview SHALL render its declared subject inside the required theme scope.

#### Scenario: Substituted preview

- **WHEN** a checked preview renders a different subject from the one declared
- **THEN** the preview contract check fails

#### Scenario: Local theme substitute

- **WHEN** a preview defines its own function with the expected theme name
- **THEN** the local function cannot satisfy the required theme scope
