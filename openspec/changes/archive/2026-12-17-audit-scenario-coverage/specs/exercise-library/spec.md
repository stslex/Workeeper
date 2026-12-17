# Spec Delta

## ADDED Requirements

### Requirement: Empty selection results

While selection is active, an empty result SHALL retain the selection count and offer Clear filter only if a tag filter is applied.

#### Scenario: Hidden selected exercises

- **WHEN** a tag filter leaves no visible exercises in selection mode
- **THEN** the selection count and Clear filter are displayed together
