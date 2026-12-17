# backup-restore Specification

## Purpose

Restore the latest compatible backup and keep one opportunity to undo a completed restore.

## Requirements

### Requirement: Latest compatible input

Restore SHALL resolve the latest backup again at confirmation and check its schema before downloading.

#### Scenario: Newer backup appears

- **WHEN** the newest file changes between prompt and confirmation
- **THEN** confirmation evaluates the new latest file

#### Scenario: Unsupported schema

- **WHEN** the newest file is too new or has no migration path
- **THEN** restore stops before download without replacing live data

### Requirement: Single undo

A completed restore SHALL expose only its own verified previous version for undo and require confirmation before reverting.

#### Scenario: Missing undo

- **WHEN** the new live database is verified but the corresponding previous version is missing
- **THEN** a stale previous pointer cannot be offered

#### Scenario: Revert

- **WHEN** the user accepts the matching undo and rollback completes
- **THEN** the previous data is restored and an undo success notice is pending
