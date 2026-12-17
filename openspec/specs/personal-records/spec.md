# personal-records Specification

## Purpose

Identify personal bests consistently in a workout and in finished history.

## Requirements

### Requirement: Eligible efforts

Records SHALL require positive repetitions and a specified weight for weighted work. The historical comparison SHALL require a finished session with a finish timestamp.

#### Scenario: Missing weight

- **WHEN** a weighted set has repetitions but no weight
- **THEN** it cannot establish a record

#### Scenario: First eligible effort

- **WHEN** there is no prior record
- **THEN** the first qualifying set can establish one

### Requirement: Ranking

Weighted records SHALL rank weight before repetitions and weightless records SHALL rank repetitions. Exact ties SHALL leave the incumbent ahead.

#### Scenario: Equal loads

- **WHEN** two weighted sets use the same weight
- **THEN** the higher repetition count wins

#### Scenario: Equal attempts

- **WHEN** the same best values occur twice in order
- **THEN** history prefers the earliest finish and then the lowest position
