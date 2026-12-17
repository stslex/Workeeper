# drive-backup Specification

## Purpose

Capture and retrieve private SQLite snapshots in the signed-in user's Drive app-data area.

## Requirements

### Requirement: Snapshot format

Each successful upload SHALL store a database file with app version, database schema, creation time, size and optional device model in file properties.

#### Scenario: Malformed metadata

- **WHEN** a file lacks mandatory manifest fields
- **THEN** it is skipped during listing

#### Scenario: Long model

- **WHEN** a model exceeds 100 characters
- **THEN** the uploaded model field is truncated to 100 characters

#### Scenario: List

- **WHEN** several backups are available
- **THEN** the list returns matching non-trashed app-data files newest first

#### Scenario: Missing bytes

- **WHEN** downloaded size differs from the manifest by more than 16 bytes
- **THEN** the snapshot is rejected as corrupt

### Requirement: Retention

After uploading, storage SHALL attempt to retain the newest three backups without turning cleanup failure into upload failure.

#### Scenario: Fourth upload

- **WHEN** four snapshots are listed after upload
- **THEN** the oldest is selected for removal

#### Scenario: Listing failure

- **WHEN** rotation cannot enumerate older files
- **THEN** the completed upload still succeeds
