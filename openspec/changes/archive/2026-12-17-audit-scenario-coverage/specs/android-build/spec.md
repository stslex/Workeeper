# Spec Delta

## ADDED Requirements

### Requirement: Manifest checks for paired releases

Release checks SHALL require the watch hardware feature only in the Wear bundle and the non-standalone marker on Wear. Both bundles SHALL exclude the prohibited advertising permissions and explicitly disable advertising ID collection.

#### Scenario: Standalone watch

- **WHEN** the Wear manifest declares a standalone application
- **THEN** release identity validation fails

#### Scenario: Advertising collection

- **WHEN** a release manifest enables advertising ID collection or requests a prohibited advertising permission
- **THEN** the release check fails for that role
