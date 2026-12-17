# Proposal

## Why

OpenSpec work added Python entry points to a repository that is moving verification into
its build and platform tools. Every new command adds a separate runtime requirement.

## What Changes

- Migrate the 37 Python files present on the PR base and the seven new checks and test
  files introduced during verification. Replace inline Python and update live callers.
- Retain the observable checks, test controls, exit codes used by automation, generated
  fixtures, release safeguards and recovery evidence. Keep historical records intact.
- Integrate the migration in the same PR as the behavior inventory.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

None. The change replaces tooling behind existing contracts.

## Impact

Gradle, local hooks, mockup and privacy verification, OpenSpec, Android and Apple CI,
Wear acceptance and Fastlane. Cache keys, release refusal paths and physical-device
limitations need explicit verification. Production application and data formats stay
unchanged. No release, upload, external notification or merge is part of this migration.
