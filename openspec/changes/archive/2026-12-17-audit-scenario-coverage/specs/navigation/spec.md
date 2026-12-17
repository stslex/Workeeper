# Spec Delta

## ADDED Requirements

### Requirement: Pending result lifetime

Ordinary navigation and plain Back SHALL clear pending results. Returning a typed result SHALL leave unrelated channels intact.

#### Scenario: Abandoned result

- **WHEN** a plain Back command is issued with a pending result
- **THEN** the earlier result is no longer available

#### Scenario: Independent destinations

- **WHEN** one destination returns a result while another channel holds an unread value
- **THEN** the unrelated value remains available
