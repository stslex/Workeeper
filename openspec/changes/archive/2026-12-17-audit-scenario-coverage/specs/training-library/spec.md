# Spec Delta

## ADDED Requirements

### Requirement: Empty selection results

An empty training list in selection mode SHALL retain the selection count and distinguish filtered results from an unfiltered empty list.

#### Scenario: Hidden selected templates

- **WHEN** a tag filter leaves no visible trainings while selection is active
- **THEN** the user sees the selection count and can clear the filter
