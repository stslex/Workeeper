# automatic-backup Specification

## Purpose

Schedule periodic snapshots and recover from network or authorization failures on Android.

## Requirements

### Requirement: Scheduling

Initial eligible sign-in SHALL bootstrap an immediate backup and daily unmetered schedule. Periodic jobs SHALL require a battery that is not low and update the existing schedule.

#### Scenario: Weekly with mobile enabled

- **WHEN** the user permits mobile data and chooses weekly
- **THEN** the job requires connectivity and repeats at a seven-day interval

#### Scenario: Manual only

- **WHEN** the user disables periodic backups
- **THEN** the periodic job is cancelled independently of one-time work

#### Scenario: Returning user

- **WHEN** an existing manual-only user signs in again
- **THEN** no periodic job is enabled

#### Scenario: Repeated enqueue

- **WHEN** an immediate job is already pending
- **THEN** another request keeps the existing job

### Requirement: Worker results

The worker SHALL acquire access before capture, clean up its temporary snapshot and distinguish retryable failures from terminal ones.

#### Scenario: Refused lease

- **WHEN** database access is refused
- **THEN** the worker fails before updating the last attempt or uploading

#### Scenario: Revoked authorization

- **WHEN** a worker reports revoked access
- **THEN** periodic work stops and the paused notification is requested

#### Scenario: Network failure

- **WHEN** connectivity fails during backup
- **THEN** the job requests retry

#### Scenario: Quota or signed out

- **WHEN** Drive storage is full or no user is authenticated
- **THEN** the job fails without requesting a retry

### Requirement: Recovery

Successful automatic backup SHALL record the success time and clear the previous error and paused notification.

#### Scenario: Successful retry

- **WHEN** upload succeeds after a prior failure
- **THEN** settings can show the new success without the previous error

### Requirement: Worker lifetime

The worker SHALL acquire its generation lease at execution time and release it even when work throws.

#### Scenario: Scheduled but idle

- **WHEN** a worker is constructed without starting the backup
- **THEN** it holds no lease

#### Scenario: Unexpected failure

- **WHEN** an admitted worker throws while performing its work
- **THEN** the worker releases its lease
