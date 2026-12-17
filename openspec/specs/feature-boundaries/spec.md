# feature-boundaries Specification

## Purpose

Keep user interface, domain operations and persistence independently replaceable.

## Requirements

### Requirement: Feature dependencies

The feature Store SHALL use an interactor for domain work. Pass-throughs may call repositories directly there. New multi-step decisions SHALL live in focused use cases.

#### Scenario: Composite operation

- **WHEN** a new operation combines several repository reads and branches on their results
- **THEN** the interactor delegates to a use case and the Store receives domain values

### Requirement: Mapping

Domain APIs SHALL expose domain types. Data conversion belongs in domain mappers, presentation conversion and localized display choices in UI mappers.

#### Scenario: Data import

- **WHEN** a production feature/ui/mapper imports a core.data type ending in DataModel
- **THEN** the UI data-boundary check rejects it

#### Scenario: Domain import

- **WHEN** a domain mapper imports a platform resource type
- **THEN** the mapper exception for data models does not permit that import

#### Scenario: Provider contracts

- **WHEN** a domain file references a permitted core data API package
- **THEN** the data import rule accepts that API dependency
