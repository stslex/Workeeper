# app-dialogs Specification

## Purpose

Present persisted recovery messages above navigation without consuming a newer attempt.

## Requirements

### Requirement: Priority

The global dialog host SHALL prioritize restore failure, restore success, undo success and undo confirmation in that order.

#### Scenario: Competing messages

- **WHEN** both failure and success are pending
- **THEN** the failure appears first above the current screen

### Requirement: Ownership

Acknowledgement SHALL clear only the matching pending owner and preserve newer messages.

#### Scenario: Delayed dismissal

- **WHEN** a previous attempt is dismissed after replacement by a new one
- **THEN** the newer notice remains pending

#### Scenario: Process restart

- **WHEN** a persisted notice has not been acknowledged
- **THEN** it can appear again on launch
