# exercise-images Specification

## Purpose

Acquire exercise photos and preserve the saved attachment across cancelled edits.

## Requirements

### Requirement: Source choice

The editor SHALL offer gallery and camera paths with camera permission specific to capture.

#### Scenario: Gallery

- **WHEN** the user chooses an existing photo
- **THEN** picking proceeds without requesting camera access

#### Scenario: Permission refused

- **WHEN** camera access is denied
- **THEN** the user can dismiss the warning or open application settings

#### Scenario: Picker cancelled

- **WHEN** selection ends without an image
- **THEN** no replacement is committed

### Requirement: Replacement

The editor SHALL store a new pick at save time before committing the new reference.

#### Scenario: Successful replacement

- **WHEN** the file and exercise writes succeed
- **THEN** reopening the exercise displays the new attachment

#### Scenario: Storage failure

- **WHEN** the candidate cannot be written
- **THEN** the editor reports the error and skips the exercise write

### Requirement: Staged removal

Removing a photo SHALL stage the edit and clear the stored reference before deleting the original file.

#### Scenario: Failed write

- **WHEN** the editor cannot persist the removal
- **THEN** the saved file survives and the draft remains available

#### Scenario: Cancelled edit

- **WHEN** the user cancels the pending removal
- **THEN** the original attachment is shown again

### Requirement: Rejected replacement

When a duplicate name prevents saving a replacement, the editor SHALL discard only a file marked as a disposable candidate and keep the edit available for correction.

#### Scenario: Private candidate

- **WHEN** a new image is stored separately and saving the exercise then fails on a duplicate name
- **THEN** the private candidate is deleted and the editor keeps the previous reference and pending pick
