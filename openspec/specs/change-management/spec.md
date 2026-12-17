# change-management Specification

## Purpose

Plan, verify and retain behavioral changes without losing the underlying decision record.

## Requirements

### Requirement: Requirement ownership

Main OpenSpec specs SHALL own transferred requirements. Active changes SHALL keep proposed deltas separate and documentation SHALL preserve context, procedures and history.

#### Scenario: Conflicting prose

- **WHEN** a historic plan disagrees with a transferred requirement
- **THEN** the current spec guides investigation alongside code and tests

#### Scenario: Future behavior

- **WHEN** a change proposes a different outcome
- **THEN** its delta remains in the change until implementation and review

### Requirement: Change closure

Implementation SHALL follow maintainer approval. Completed changes SHALL be independently reviewed, synchronized and archived with tracked task status and updated coverage.

#### Scenario: New capability

- **WHEN** an approved change is closed
- **THEN** the main spec and index agree and the change is discoverable in the archive

#### Scenario: No inventory

- **WHEN** validation runs with no main specs
- **THEN** the project inventory check fails even if the CLI has no findings

### Requirement: Scenario evidence inventory

Each current scenario SHALL have one evidence row. Direct and partial coverage SHALL cite a readable repository file and a searchable check or procedure. Gaps SHALL describe the missing check.

#### Scenario: Missing evidence row

- **WHEN** a new scenario is added without a matrix entry
- **THEN** the OpenSpec check fails and names the missing scenario

#### Scenario: Duplicate evidence row

- **WHEN** two entries classify the same scenario in one capability
- **THEN** the OpenSpec check rejects the duplicate

#### Scenario: Stale check reference

- **WHEN** the cited text no longer occurs in its source file
- **THEN** the OpenSpec check rejects the dangling reference
