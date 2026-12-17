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
