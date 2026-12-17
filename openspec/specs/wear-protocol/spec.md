# wear-protocol Specification

## Purpose

Exchange bounded active-workout outlines and commands between Android phone and Wear OS.

## Requirements

### Requirement: Wire limits

Schema 2 SHALL use /workeeper/wear/v1/rpc and a 16,384-byte envelope with 512 bytes reserved for command response overhead.

#### Scenario: Oversized outline

- **WHEN** a snapshot cannot fit the outline budget with its widest grant
- **THEN** the phone returns PayloadTooLarge without a partial actionable outline

### Requirement: Default target

The first pending exercise SHALL select its first incomplete position. A non-skipped exercise with no sets SHALL stop the search.

#### Scenario: No sets

- **WHEN** the first pending exercise has no sets and a later one is actionable
- **THEN** the first exercise is selected without a position

#### Scenario: Progress

- **WHEN** one exercise is skipped and another has all its nonempty sets done
- **THEN** only the latter counts in finished and total progress

### Requirement: Command values

Completion SHALL require an open set on a non-skipped exercise, 1–999 repetitions and a null or bounded weight of 0–99,999 hundredths of a kilogram. Weightless work SHALL explicitly encode weightHundredthsKg as null.

#### Scenario: Out of bounds

- **WHEN** the watch sends 1,000 repetitions
- **THEN** the phone rejects the value

#### Scenario: Invalid weight

- **WHEN** a weightless command includes zero weight
- **THEN** the phone rejects the field

#### Scenario: Missing key

- **WHEN** the field is omitted entirely
- **THEN** decoding rejects the numeric encoding

#### Scenario: Skip change

- **WHEN** a skip command requests the current skip state
- **THEN** the change is ineligible
