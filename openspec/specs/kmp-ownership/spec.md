# kmp-ownership Specification

## Purpose

Verify the source, dependency and resource boundaries of migrated modules.

## Requirements

### Requirement: Ownership checks

Tracked Kotlin and declared dependency edges SHALL match the migration inventory including exported visibility.

#### Scenario: Orphan file

- **WHEN** a tracked Kotlin file belongs to no intended compilation
- **THEN** the ownership gate identifies the discrepancy

#### Scenario: Narrowed dependency

- **WHEN** a required API edge becomes implementation-only
- **THEN** the dependency check fails

### Requirement: Shared resources

Shared resource identifiers SHALL retain their declared owner and required variants. Non-composable resolution SHALL use the injected resolver.

#### Scenario: Resource moved

- **WHEN** a required string is moved to the wrong module
- **THEN** resource verification reports the ownership mismatch
