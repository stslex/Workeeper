# platform-verification Specification

## Purpose

Distinguish platform builds, runtime tests, installed-app behavior and visual evidence.

## Requirements

### Requirement: Native coverage

Device link proof SHALL check distinct fresh device binaries independently from simulator execution.

#### Scenario: Aliased files

- **WHEN** two required links resolve to the same file or hard link
- **THEN** the proof fails

#### Scenario: Simulator pass

- **WHEN** the simulator suite passes
- **THEN** physical hardware remains unqualified

### Requirement: Device suite selection

Each concrete instrumented case SHALL carry the canonical Smoke or Regression annotation on the test or its concrete class.

#### Scenario: Inherited marker

- **WHEN** only an abstract ancestor declares a suite
- **THEN** the selector rule rejects the uncovered case

#### Scenario: Open test class

- **WHEN** an annotated open class declares a test
- **THEN** the rule rejects the inheritable test

### Requirement: Screenshot coverage

Modules applying the golden gate SHALL compare executed golden cases against committed direct PNG entries and keep ordinary unit tests separate.

#### Scenario: Missing screenshot execution

- **WHEN** fewer non-skipped golden cases run than counted images
- **THEN** visual verification fails
