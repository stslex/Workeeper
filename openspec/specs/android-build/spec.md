# android-build Specification

## Purpose

Build compatible Android phone and Wear artifacts for development and store distribution.

## Requirements

### Requirement: Variant identity

The corresponding phone and Wear variants SHALL share application ID and signing configuration with a separate .dev identity for development.

#### Scenario: Matched pair

- **WHEN** the development phone and watch artifacts are built
- **THEN** both use the development application ID

#### Scenario: Store release

- **WHEN** store bundles are inspected
- **THEN** both carry the production identity and distinct device roles

### Requirement: Version partition

The Wear code SHALL equal the catalog phone code plus 1,000,000 with a range guard on the phone code.

#### Scenario: Boundary

- **WHEN** the phone code reaches the reserved offset
- **THEN** configuration rejects the collision

### Requirement: Build type

Release builds SHALL apply optimization and resource shrinking. Performance evidence SHALL name its build type.

#### Scenario: Shipping measurement

- **WHEN** a navigation timing claim is made for shipped behavior
- **THEN** a debug-only run is insufficient to support it

### Requirement: Manifest checks for paired releases

Release checks SHALL require the watch hardware feature only in the Wear bundle and the non-standalone marker on Wear. Both bundles SHALL exclude the prohibited advertising permissions and explicitly disable advertising ID collection.

#### Scenario: Standalone watch

- **WHEN** the Wear manifest declares a standalone application
- **THEN** release identity validation fails

#### Scenario: Advertising collection

- **WHEN** a release manifest enables advertising ID collection or requests a prohibited advertising permission
- **THEN** the release check fails for that role
