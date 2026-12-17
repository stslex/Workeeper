# Spec Delta

## ADDED Requirements

### Requirement: Export consent

Enabling export SHALL avoid overlapping Drive file access prompts and require the grant before enabling uploads.

#### Scenario: Repeated enable

- **WHEN** the user asks to enable export while authorization is in progress
- **THEN** no second grant request starts

#### Scenario: Access declined

- **WHEN** the user declines the optional permission
- **THEN** export stays disabled and a message explains that access is needed

### Requirement: Cleanup without creation

Snapshot cleanup SHALL skip deletion without Drive file access and SHALL never create a missing export folder.

#### Scenario: No export folder

- **WHEN** cleanup runs with access but finds no export folder
- **THEN** it creates no folder and deletes no files

#### Scenario: Lost access

- **WHEN** the file grant is absent when deletion is requested
- **THEN** cleanup completes without touching remote files
