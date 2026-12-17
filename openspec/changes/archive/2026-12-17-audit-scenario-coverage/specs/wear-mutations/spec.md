# Spec Delta

## ADDED Requirements

### Requirement: Durable replay

A recognized successful mutation SHALL remain idempotent after its original authority expires.

#### Scenario: Replay after expiry

- **WHEN** an identical committed command returns after expiry and its receipt is still current
- **THEN** the phone acknowledges the prior result without reapplying the workout mutation or advancing its revision
