# database-replacement Specification

## Purpose

Preserve a recoverable database across an exclusive replacement transaction.

## Requirements

### Requirement: Before mutation

Replacement SHALL stage a private source and verify capacity and eligibility before replacing live data.

#### Scenario: Insufficient capacity

- **WHEN** the capacity check fails
- **THEN** the serving generation stays usable without a journal claim or swap

#### Scenario: Nested transaction

- **WHEN** a caller requests restore from inside an existing transaction
- **THEN** the nested request is refused without deadlock

### Requirement: Ownership boundary

Restore SHALL retain the attempt-specific undo image across an uncertain journal claim. Android prepares it before restart quiescence. iOS excludes writers before the final checkpoint and capture.

#### Scenario: Uncertain claim

- **WHEN** the durable journal claim has an ambiguous result
- **THEN** ordinary replacement admission remains sealed and the assets survive

#### Scenario: Restart policy

- **WHEN** Android reaches its production restart boundary
- **THEN** the runtime drains UI, worker and Wear access before database close and owns the restart without a second Settings restart

#### Scenario: Rollback request

- **WHEN** the user reverts the last restore
- **THEN** rollback uses its exact undo reference without creating another undo

### Requirement: Replacement lifetime on Android

After submission, an Android restore SHALL finish its transaction from a privately staged source independently of the requesting coroutine.

#### Scenario: Caller cancellation

- **WHEN** the caller is cancelled and deletes its temporary file after submission, with no other failure
- **THEN** the accepted transaction can still commit the staged data
