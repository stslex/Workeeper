# ios-host Specification

## Purpose

Launch the shared application on iOS with local persistence and platform-owned integrations.

## Requirements

### Requirement: Scene ownership

The iOS scene SHALL host the shared controller in its window and open the local database under Application Support/Workeeper.

#### Scenario: Successful launch

- **WHEN** startup validation succeeds
- **THEN** the shared UI appears and saved templates survive relaunch

#### Scenario: Unavailable database

- **WHEN** startup cannot serve the database
- **THEN** the user sees a recovery surface with Retry that can run without the regular graph

### Requirement: Native integrations

The host SHALL handle camera, picker and external link requests while keeping Drive backup unavailable.

#### Scenario: Camera denied

- **WHEN** the user follows the denied-camera settings action from an active foreground scene
- **THEN** the request opens application settings

#### Scenario: Picked image

- **WHEN** a selected photo is saved and the app relaunches
- **THEN** the attachment is available for preview and full-screen viewing

#### Scenario: Privacy policy

- **WHEN** the user follows the policy link
- **THEN** the host submits the URL to the platform handler
