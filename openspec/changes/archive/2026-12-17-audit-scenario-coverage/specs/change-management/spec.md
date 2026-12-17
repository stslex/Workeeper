# Spec Delta

## ADDED Requirements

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
