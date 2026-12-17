# database-migrations Specification

## Purpose

Upgrade compatible workout databases without destructive fallback or loss of duplicate set entries.

## Requirements

### Requirement: Supported paths

Schema 7 SHALL accept the current version and supported forward paths 5 to 6 and 6 to 7.

#### Scenario: Old supported version

- **WHEN** a version 5 database opens
- **THEN** both migrations run in order

#### Scenario: No path

- **WHEN** restore sees version 4 or a newer schema than the app knows
- **THEN** compatibility admission fails without resetting the live database

### Requirement: Temporary records

Migration from 5 to 6 SHALL initialize existing exercises as reusable and remove orphan ad hoc training rows.

#### Scenario: Historical quick start

- **WHEN** an ad hoc training has no associated session
- **THEN** the orphan disappears while a training referenced by a session survives

### Requirement: Target reconciliation

The migration to version 7 SHALL retain colliding set rows by reassigning positions before enforcing uniqueness and initialize Wear revision tracking.

#### Scenario: Duplicate positions

- **WHEN** two set rows share a performed exercise and position before upgrade
- **THEN** both survive with distinct positions

#### Scenario: Clean input

- **WHEN** no collision exists
- **THEN** no reconciliation count is reported

### Requirement: Independent position repair

Schema 7 migration SHALL place duplicates above the previous maximum position of their own performed exercise.

#### Scenario: Sparse positions

- **WHEN** two performed exercises have colliding sets and different gaps in their positions
- **THEN** the additional positions start above each exercise's own maximum and every set survives
