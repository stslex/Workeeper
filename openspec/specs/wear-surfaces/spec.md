# wear-surfaces Specification

## Purpose

Keep the Tile, ambient display and ongoing activity aligned with the controller.

## Requirements

### Requirement: Tile refresh

Tile rendering SHALL use available presentation data and avoid repeated refreshes within 60 seconds of a completed handshake.

#### Scenario: Rapid redraw

- **WHEN** the Tile renders shortly after a successful refresh
- **THEN** the redraw alone starts no new handshake

### Requirement: Ambient safety

Ambient transitions SHALL check expiry against a monotonic deadline without granting new authority.

#### Scenario: Clock change

- **WHEN** the wall clock moves backwards during ambient mode
- **THEN** the mutation deadline is unchanged

#### Scenario: Expiry check fails

- **WHEN** the watch cannot establish current eligibility
- **THEN** the controller does not become interactive

### Requirement: Ongoing access

Ongoing notifications SHALL depend on notification access independently of workout availability.

#### Scenario: Denied permission

- **WHEN** notification access is denied
- **THEN** the workout controller remains usable and enabling notifications requires an explicit action
