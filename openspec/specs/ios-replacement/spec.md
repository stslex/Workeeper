# ios-replacement Specification

## Purpose

Switch local data generations in process and recover from interruptions on subsequent iOS launches.

## Requirements

### Requirement: Preflight and switch

Replacement SHALL validate a private staged source, check capacity, drain old work and preserve the precise pre-image before installing incoming data.

#### Scenario: Late write

- **WHEN** a write succeeds during staging before the final checkpoint
- **THEN** the compensation image includes it

#### Scenario: Insufficient storage

- **WHEN** the capacity check cannot establish safe space
- **THEN** no immutable undo is published and the journal remains unclaimed

#### Scenario: Successful switch

- **WHEN** commit, verification, terminal delivery and activation succeed
- **THEN** a fresh generation reads it without a process restart

### Requirement: Prepared replay

A prepared restore SHALL compensate from its own undo even after live rename.

#### Scenario: Interrupted rename

- **WHEN** incoming rows are installed without durable commit
- **THEN** ordinary launch restores the owned pre-image

#### Scenario: Missing undo

- **WHEN** only a previous attempt has an undo file
- **THEN** the app retains evidence and refuses to substitute that file

### Requirement: Committed replay

Committed restore recovery SHALL verify the required staged source and existing live data without creating a missing database.

#### Scenario: Transient failure

- **WHEN** opening the committed database fails temporarily
- **THEN** the journal remains available to Retry

#### Scenario: Invalid candidate

- **WHEN** the committed live schema is rejected and the owned undo is usable
- **THEN** compensation uses that exact undo

#### Scenario: Verified commit

- **WHEN** incoming data is valid but its undo is absent
- **THEN** the incoming rows remain and an unrelated earlier undo is cleared

#### Scenario: Pending delivery

- **WHEN** terminal publication fails after commit
- **THEN** normal serving can remain blocked and Retry can publish for the same owner without another swap

#### Scenario: Committed rollback

- **WHEN** the rollback has already consumed its source
- **THEN** finalization can resume without repeating the rollback
