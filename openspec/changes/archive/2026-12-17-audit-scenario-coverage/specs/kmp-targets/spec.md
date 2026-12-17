# Spec Delta

## ADDED Requirements

### Requirement: Native target inventory

Native target verification SHALL reject an extra configured Native target even when every required target is present.

#### Scenario: Unexpected target

- **WHEN** a checked project adds a Native target outside the declared set
- **THEN** the Native target check fails
