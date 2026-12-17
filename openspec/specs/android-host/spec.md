# android-host Specification

## Purpose

Route Android launches safely and provide native access to capture and diagnostic tools.

## Requirements

### Requirement: Launch priority

An interrupted restore requiring recovery SHALL take priority over a startup migration route and prevent ordinary application entry.

#### Scenario: Both decisions

- **WHEN** both startup decisions point to recovery
- **THEN** the interrupted-restore scenario opens in the recovery activity

### Requirement: Recovery actions

Recovery SHALL offer diagnostic export and permit raw export when a durable copy is available. Continue SHALL require an eligible interrupted restore, a successful check and confirmation.

#### Scenario: Startup migration

- **WHEN** the activity opens for a migration failure
- **THEN** Continue is hidden

#### Scenario: Failed check

- **WHEN** a requested continuation fails the integrity check
- **THEN** the app stays in recovery without restarting

### Requirement: Platform data boundaries

Android SHALL treat camera hardware as optional and exclude restore-state preferences from platform cloud and device transfer rules.

#### Scenario: No camera

- **WHEN** the device lacks a camera
- **THEN** the manifest does not require camera hardware for installation

#### Scenario: System transfer

- **WHEN** restore control state exists during a transfer
- **THEN** the declared backup rules exclude that state

### Requirement: Recovery confirmation ownership

Continue SHALL recheck the interrupted attempt after confirmation and abandon only the attempt the user reviewed.

#### Scenario: Changed recovery owner

- **WHEN** the interrupted attempt changes after the integrity check and before confirmation
- **THEN** the current attempt survives and the old confirmation cannot restart the app
