# settings Specification

## Purpose

Configure appearance and Home preferences and reach archive and project information.

## Requirements

### Requirement: Preferences

Settings SHALL offer theme and start-card mode selection and resolve unknown values to system appearance and the weekly card.

#### Scenario: Reopen

- **WHEN** a valid preference is saved and settings reopen
- **THEN** the selected choice is reflected

#### Scenario: Obsolete preference

- **WHEN** a stored mode is unknown
- **THEN** the week mode is selected

### Requirement: General actions

Settings SHALL expose archive access and links for the project, license and privacy policy independently of Drive support.

#### Scenario: Open archive

- **WHEN** the user taps Archive
- **THEN** the archive destination opens

#### Scenario: External information

- **WHEN** the user taps the license link
- **THEN** the platform receives a request to open the license

### Requirement: Backup visibility

The iOS settings screen SHALL suppress backup content and ignore backup actions even with stale state.

#### Scenario: Unavailable provider

- **WHEN** a queued backup action reaches iOS settings
- **THEN** no provider operation, dialog or progress overlay starts
