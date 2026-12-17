# telemetry Specification

## Purpose

Limit duplicate diagnostic events and keep local comparison data out of reports.

## Requirements

### Requirement: Duplicate suppression

The shared filter SHALL suppress consecutive equal keys within a rolling two-second monotonic window including the boundary.

#### Scenario: Burst

- **WHEN** the same key repeats every second
- **THEN** only the first occurrence reaches the sink until the interval is exceeded

#### Scenario: New event

- **WHEN** the next key differs even though its hash matches
- **THEN** the new event is eligible

### Requirement: Platform sinks

A missing Firebase sink SHALL be tolerated. Local deduplication keys SHALL stay out of transmitted messages.

#### Scenario: iOS holder

- **WHEN** shared code logs a Firebase event on iOS
- **THEN** the holder performs no remote operation

#### Scenario: Sensitive state

- **WHEN** a Store action is reported
- **THEN** its runtime payload is not serialized into the diagnostic label
