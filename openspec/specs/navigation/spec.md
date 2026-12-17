# navigation Specification

## Purpose

Navigate among typed destinations while retaining screen state and delivering results once.

## Requirements

### Requirement: Primary destinations

The app SHALL open on Home and support Home, Exercises and Trainings as single-top bottom destinations.

#### Scenario: Repeat tap

- **WHEN** the top destination is selected again
- **THEN** no duplicate top screen is pushed

#### Scenario: Root back

- **WHEN** back is invoked at the sole entry
- **THEN** the shared stack remains nonempty and the platform handles root back

### Requirement: Results

Returning a typed result SHALL deliver it to the waiting consumer once and clear it after delivery.

#### Scenario: Return from a saved plan

- **WHEN** the caller receives a save result and recomposes
- **THEN** it does not receive the same result twice

#### Scenario: No result

- **WHEN** the editor leaves without saving
- **THEN** the caller receives no save instruction

### Requirement: Pending result lifetime

Ordinary navigation and plain Back SHALL clear pending results. Returning a typed result SHALL leave unrelated channels intact.

#### Scenario: Abandoned result

- **WHEN** a plain Back command is issued with a pending result
- **THEN** the earlier result is no longer available

#### Scenario: Independent destinations

- **WHEN** one destination returns a result while another channel holds an unread value
- **THEN** the unrelated value remains available
