# dependency-injection Specification

## Purpose

Construct scoped dependencies for an app generation and retain each Store under its own entry.

## Requirements

### Requirement: Graph boundaries

Application services SHALL belong to the current app graph. Feature extensions SHALL bind their route arguments and scope injected handlers and handler stores to the feature.

#### Scenario: Separate destinations

- **WHEN** two entries use the same feature with different arguments
- **THEN** each resolves handlers and arguments in its own extension

#### Scenario: Accidental singleton

- **WHEN** a handler is annotated with AppScope
- **THEN** the scope check rejects the binding

### Requirement: Store retention

The Store binding SHALL remain unscoped in Metro and the current ViewModel store SHALL own retention.

#### Scenario: Recomposition

- **WHEN** the same entry requests its Store again
- **THEN** the retained Store is reused

#### Scenario: Entry disposal

- **WHEN** the entry owner is cleared
- **THEN** its Store can be released independently of the app graph

### Requirement: Android graph identity

The Android application graph SHALL retain its own analytics holder across repeated lookups.

#### Scenario: Second graph

- **WHEN** two independently constructed application graphs each resolve their analytics holder
- **THEN** the two holders are distinct instances
