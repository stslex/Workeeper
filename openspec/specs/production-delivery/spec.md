# production-delivery Specification

## Purpose

Constrain production upload, retries and Wear distribution to the reviewed release.

## Requirements

### Requirement: Pinned release

Production SHALL guard the release ref, increasing version code, matching catalog and open mergeable PR head against the dispatch SHA, then recheck before upload.

#### Scenario: Moved branch

- **WHEN** the PR head changes after verification
- **THEN** the phone upload is blocked

#### Scenario: Listing drift

- **WHEN** a compared Play item differs from both its previous release value and local value
- **THEN** default publication stops before overwriting edits

### Requirement: Independent retry choices

The skip_buid_checks and skip_ui_tests inputs SHALL independently select build and both UI suites. The guard must succeed with a nonempty pin and the run must remain uncancelled.

#### Scenario: Build-only bypass

- **WHEN** only the build skip input is set
- **THEN** both UI suites must still pass

#### Scenario: UI bypass

- **WHEN** only UI checks are skipped
- **THEN** the build still has to succeed

### Requirement: Delivery order

Phone deployment SHALL precede tagging, guarded release merge and Wear delivery for the same revision. Wear SHALL default to wear:internal and restrict recovery overrides to non-public Wear tracks.

#### Scenario: Failed Wear upload

- **WHEN** phone deployment already succeeded
- **THEN** Wear can be retried from the release tag without a second phone upload

#### Scenario: Already present

- **WHEN** the Wear version is already on the target track
- **THEN** the recovery path skips the duplicate

#### Scenario: Invalid track

- **WHEN** a recovery override requests a phone track, wear:production or wear:beta
- **THEN** the upload is refused

### Requirement: Secondary artifacts

Release tags matching release-* SHALL trigger the GitHub APK workflow. The beta deploy path SHALL stay disabled in the current setup.

#### Scenario: Tagged release

- **WHEN** a release tag is pushed
- **THEN** the store-release APK is built for a GitHub Release
