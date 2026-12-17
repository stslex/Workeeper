# performance-traces Specification

## Purpose

Measure Android startup and screen rendering with separate trace lifetimes.

## Requirements

### Requirement: Initial display

Time to initial display SHALL associate a navigation trace with placement of the matching destination.

#### Scenario: Destination placement

- **WHEN** the target screen is placed for the active measurement
- **THEN** the trace can finish for that destination

#### Scenario: Other destination

- **WHEN** an unrelated screen reports placement
- **THEN** it cannot complete the pending destination measurement

### Requirement: Trace separation

Startup, navigation and per-screen rendering SHALL be measured separately.

#### Scenario: Superseded navigation

- **WHEN** another navigation begins while the first is still pending
- **THEN** the superseded trace stops marked aborted

#### Scenario: Rendering ends

- **WHEN** the screen leaves composition
- **THEN** the rendering trace stops with available frame counters

#### Scenario: Activity recreation

- **WHEN** an Android activity is recreated within the same process
- **THEN** activity timing can restart without repeating process startup timing
