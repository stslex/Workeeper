# home-dashboard Specification

## Purpose

Return to an active workout, inspect recent activity and reach common actions.

## Requirements

### Requirement: Activity links

Home SHALL expose the active workout when present and open recent sessions by identity.

#### Scenario: Active session

- **WHEN** the user taps the active session
- **THEN** the existing workout resumes

#### Scenario: No active session

- **WHEN** a stale tap occurs without an active session
- **THEN** it starts no workout

### Requirement: Destinations

Home SHALL provide access to progress, settings and the training picker.

#### Scenario: See all

- **WHEN** the user chooses all templates in the picker
- **THEN** the picker closes and the training library opens
