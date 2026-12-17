# Spec Delta

## ADDED Requirements

### Requirement: Protected resource content

Checked resource catalogs SHALL preserve declared text, placeholders and protected PNG contents and membership.

#### Scenario: Changed placeholder

- **WHEN** a checked string acquires an unsupported format placeholder
- **THEN** the check fails until the expected content is restored

#### Scenario: Changed protected image

- **WHEN** a protected PNG is modified or removed
- **THEN** resource verification reports the difference
