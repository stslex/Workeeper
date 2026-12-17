# wear-mutations Specification

## Purpose

Protect the phone's authoritative workout against stale or duplicate watch commands.

## Requirements

### Requirement: Identity and replay

The phone SHALL validate command identity, target and authority and commit a successful mutation with its receipt.

#### Scenario: Identical replay

- **WHEN** the phone recognizes an already applied command
- **THEN** no second set is created

#### Scenario: Changed payload

- **WHEN** an existing command identity is reused with altered values
- **THEN** the altered request cannot replay a success

#### Scenario: Expiry

- **WHEN** a fresh mutation arrives at the 120-second grant boundary
- **THEN** the expired authority is refused
