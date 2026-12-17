# restore-recovery Specification

## Purpose

Resolve interrupted database work before opening Android application features.

## Requirements

### Requirement: Replay

Startup SHALL reconcile same-install attempts using their exact durable references and reject foreign ownership.

#### Scenario: Prepared

- **WHEN** a prepared restore has a usable matching undo and no durable commit
- **THEN** recovery uses the owned undo image for compensation

#### Scenario: Corrupt journal

- **WHEN** the same-install journal cannot be interpreted safely
- **THEN** the app routes to recovery without a speculative swap

#### Scenario: Committed

- **WHEN** the durable record indicates completion
- **THEN** recovery verifies live data before finalizing the outcome and can compensate only from its own undo

#### Scenario: Missing assets

- **WHEN** a prepared restore lacks its undo or a committed restore lacks its required staged source
- **THEN** recovery blocks normal use rather than selecting another file

#### Scenario: Foreign install

- **WHEN** transferred state belongs to another installation
- **THEN** the transferred protocol state is discarded without swapping the live database

### Requirement: Terminal delivery

A recovery result SHALL remain replayable until its matching dialog is durably published and acknowledged.

#### Scenario: Lost acknowledgement

- **WHEN** publication succeeded but acknowledgement failed
- **THEN** the next attempt can repeat publication without creating a second distinct notice

#### Scenario: Wrong pointer

- **WHEN** a success notice promises an undo belonging to a different attempt
- **THEN** recovery withholds the invalid success

### Requirement: Rollback ownership

Android recovery SHALL clear an active undo only when it matches the rollback source and report compensation for a failed restore separately from a user undo.

#### Scenario: Independent undo

- **WHEN** a committed compensation is finalized while an unrelated undo is active
- **THEN** the unrelated undo remains available and the coordinator attempts to delete only the compensation source

### Requirement: Legacy undo adoption

Android recovery SHALL require a legacy restore marker or explicit availability metadata before adopting a pre-restore file.

#### Scenario: Unowned file

- **WHEN** only the old database copy exists without a marker or availability metadata
- **THEN** the file alone does not establish an active undo
