# release-branches Specification

## Purpose

Prepare a signed Android release or hotfix and keep the release and development branches aligned.

## Requirements

### Requirement: Release cut

Release cuts SHALL use a minor bump from dev or a patch bump from master for hotfixes and verify the signed version commit.

#### Scenario: Dry run

- **WHEN** the release cut runs in dry mode
- **THEN** the temporary bump path is exercised without opening a release PR

#### Scenario: Normal cut

- **WHEN** the version commit is verified
- **THEN** the release/release-v.X.Y.Z branch targets master

### Requirement: Branch guard

PRs targeting master SHALL require the release branch naming pattern. Master pushes SHALL initiate synchronization back to dev.

#### Scenario: Direct feature branch

- **WHEN** a feature branch targets master
- **THEN** the source-branch guard fails

#### Scenario: Release integrated

- **WHEN** master advances
- **THEN** the sync workflow can open a PR into dev
