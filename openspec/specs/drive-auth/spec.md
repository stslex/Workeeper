# drive-auth Specification

## Purpose

Authorize Android backup independently from profile enrichment and visible file export.

## Requirements

### Requirement: Required grant

Drive sign-in SHALL require app-data access and tolerate missing optional email or profile permissions.

#### Scenario: Partial grant

- **WHEN** authorization omits app-data access
- **THEN** backup sign-in does not complete

#### Scenario: Only app data

- **WHEN** the account grants app-data without profile access
- **THEN** backup can proceed without a fetched profile

#### Scenario: Consent required

- **WHEN** authorization needs user interaction
- **THEN** the Android host receives a resolution request

### Requirement: Token failure

Storage operations SHALL invalidate and retry once on an unauthorized response. Sign-out SHALL clear local credentials despite remote revocation errors.

#### Scenario: Persistent rejection

- **WHEN** the retry also returns 401
- **THEN** the operation reports revoked authorization

#### Scenario: Offline sign-out

- **WHEN** remote revocation fails while signing out
- **THEN** the local account is cleared

### Requirement: Incremental authorization

Adding Drive file access SHALL preserve the signed-in account when the grant supplies no identity and invalidate a cached token if no new token is supplied.

#### Scenario: Identity omitted

- **WHEN** the user grants file access without returning new identity information
- **THEN** the existing account remains selected

#### Scenario: Token omitted

- **WHEN** file access is granted without a new access token
- **THEN** the old cached token is cleared
