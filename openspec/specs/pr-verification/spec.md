# pr-verification Specification

## Purpose

Reject missing verification results and check Android, iOS and visual impact on pull requests.

## Requirements

### Requirement: Linux aggregation

The unified build SHALL require successful unit, assembly and golden, and static analysis producers for its aggregate. Release bundle identity and iOS checks SHALL remain separate.

#### Scenario: Missing producer

- **WHEN** a required Linux job is skipped or fails
- **THEN** the aggregate cannot pass

#### Scenario: Swapped artifacts

- **WHEN** the bundle identity control swaps phone and watch artifacts
- **THEN** the check must detect the mismatch

### Requirement: Shared cache writes

Unified PR, manual and reusable invocations SHALL keep shared caches read-only. Direct pushes to dev or master SHALL restrict writes to the designated Linux assembly and macOS producers.

#### Scenario: PR

- **WHEN** a PR encounters a missing native cache
- **THEN** it builds the missing inputs without publishing a shared entry

### Requirement: Apple selection

Only a direct pull request with a verified PR context, matching workflow, exact dev base and no ref override SHALL take the compile-only path. Both modes SHALL build app and test products for testing.

#### Scenario: Direct dev PR

- **WHEN** all selector conditions hold
- **THEN** simulator test sources and device targets compile without a simulator test run

#### Scenario: Ambiguous call

- **WHEN** a ref override, different base or reusable caller makes the context ineligible
- **THEN** the full Native simulator and install-epoch path runs

### Requirement: Mockup protection

Non-master PRs SHALL compare the appearance contract against the merge base with their actual target branch and exercise the known negative.

#### Scenario: Stacked PR

- **WHEN** the target is another feature branch
- **THEN** the comparison uses that branch and undeclared root-token changes fail

#### Scenario: Broken control

- **WHEN** the known negative passes
- **THEN** the mockup gate fails

### Requirement: Mockup negative control

The known negative SHALL reproduce the specific zero-width navigation failure before its nonzero exit is accepted.

#### Scenario: Unrelated failure

- **WHEN** the negative exits unsuccessfully without measuring the zero-width pill
- **THEN** the workflow rejects the control
