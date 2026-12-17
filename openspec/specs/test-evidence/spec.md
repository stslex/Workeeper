# test-evidence Specification

## Purpose

Verify actual test execution, required identities and negative controls for local and hosted checks.

## Requirements

### Requirement: Local gates

Forced Gradle evidence SHALL use --rerun-tasks and --no-build-cache and report the full actionable task summary with all actionable tasks executed.

#### Scenario: Cached result

- **WHEN** a required local gate reports any cached or up-to-date tasks
- **THEN** the run cannot establish forced execution

### Requirement: Hosted evidence

CI verification SHALL force tests and verification tasks while permitting compilation reuse. Host results SHALL meet the configured floor and allowed skip list.

#### Scenario: Stale report

- **WHEN** old XML would supply missing testcases
- **THEN** the old cases do not count

#### Scenario: Below floor

- **WHEN** fewer than 386 fresh suites or 3,043 test cases are available
- **THEN** the current host floor fails

#### Scenario: Missing identity

- **WHEN** a named required test is absent but aggregate counts pass
- **THEN** the identity check still fails

### Requirement: Mutation controls

A negative control SHALL preserve the original bytes and distinguish a failed assertion from an invalid build.

#### Scenario: Compilation failure

- **WHEN** the mutation prevents compilation
- **THEN** the harness restores the input and reports an invalid control instead of a red test
