# Spec Delta

## ADDED Requirements

### Requirement: Incremental authorization

Adding Drive file access SHALL preserve the signed-in account when the grant supplies no identity and invalidate a cached token if no new token is supplied.

#### Scenario: Identity omitted

- **WHEN** the user grants file access without returning new identity information
- **THEN** the existing account remains selected

#### Scenario: Token omitted

- **WHEN** file access is granted without a new access token
- **THEN** the old cached token is cleared
