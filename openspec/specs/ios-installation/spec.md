# ios-installation Specification

## Purpose

Preserve a stable local installation identity for recovery ownership checks.

## Requirements

### Requirement: Epoch publication

First use SHALL publish one durable identity in backup-excluded storage without overwriting an existing winner.

#### Scenario: Concurrent readers

- **WHEN** two clients initialize the same installation
- **THEN** both resolve the same identity

#### Scenario: Damaged file

- **WHEN** the published identity is malformed
- **THEN** its bytes survive for diagnosis without adopting an orphan candidate

### Requirement: Foreign state

A foreign epoch SHALL invalidate restore-owned pending state without clearing unrelated preferences.

#### Scenario: Transferred state

- **WHEN** the journal and pending restore notices belong to another installation
- **THEN** stale restore dialogs are cleared without applying that restore
