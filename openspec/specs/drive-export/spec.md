# drive-export Specification

## Purpose

Optionally publish a readable workout snapshot to a visible Drive folder.

## Requirements

### Requirement: Consent and independence

Export SHALL require both an enabled preference and Drive file access. Its failure SHALL leave the binary backup outcome unchanged.

#### Scenario: Missing grant

- **WHEN** export is enabled without the grant
- **THEN** no upload occurs

#### Scenario: Background backup

- **WHEN** a worker receives a binary failure result after starting the attempt
- **THEN** it still awaits eligible export work and retains the binary result

### Requirement: Content

The version 1 JSON export SHALL represent a consistent database snapshot with UTC times including archived and ad hoc records and excluding local image paths.

#### Scenario: Empty database

- **WHEN** there are no workout rows
- **THEN** a valid envelope contains empty collections

#### Scenario: Local attachment

- **WHEN** an exercise references a photo
- **THEN** the local path is absent from the JSON

### Requirement: Visible files

Exports SHALL target the Workeeper folder, rotate timestamped JSON files to the newest three on a best-effort basis and serialize uploads with deletion.

#### Scenario: Missing folder

- **WHEN** a cached folder is missing at upload
- **THEN** storage attempts to recreate it and retries once

#### Scenario: Disable

- **WHEN** the user turns off export
- **THEN** the preference turns off before cleanup attempts to remove the snapshots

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
