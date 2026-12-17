# contributor-workflow Specification

## Purpose

Keep signed contributions, investigation and review traceable to the intended branch.

## Requirements

### Requirement: Contribution flow

Work SHALL target dev by default with signed conventional commits and an unmerged PR for maintainer review.

#### Scenario: Review feedback

- **WHEN** a reviewer reports a defect
- **THEN** the author reproduces and classifies it before fixing or explaining the disposition

#### Scenario: Stack changes

- **WHEN** a lower branch changes after verification
- **THEN** dependent work is rebased and verified on its new base

### Requirement: Repository discovery

Graph queries SHALL use the pinned read-only wrapper and decisions SHALL be verified against current source.

#### Scenario: Stale graph

- **WHEN** the index points to a removed source path
- **THEN** the current implementation controls the factual finding and routine work does not regenerate the graph

### Requirement: Agent integration

The project SHALL distinguish mention-triggered Claude assistance, manually dispatched review and Copilot environment setup.

#### Scenario: Copilot setup

- **WHEN** the setup job runs
- **THEN** it installs the same pinned OpenSpec version as the contract workflow

#### Scenario: Automated checks

- **WHEN** CI passes without a review
- **THEN** approval cannot be inferred from that result
