# exercise-charts Specification

## Purpose

Compare chronological session results across exercise metrics and calendar ranges.

## Requirements

### Requirement: Scope

The chart SHALL support exercise selection, all history and 30, 90 and 365 day calendar windows.

#### Scenario: No explicit target

- **WHEN** the user opens progress without an exercise identifier
- **THEN** the last trained exercise is used when available

#### Scenario: Insufficient history

- **WHEN** only one session supplies a point
- **THEN** the screen reports insufficient data instead of a trend

### Requirement: Session aggregation

Charts SHALL preserve one point per plottable session in finish order and distinguish eligible values from total set count.

#### Scenario: Same day

- **WHEN** two workouts finish on the same day
- **THEN** both points remain in order

#### Scenario: Missing weight

- **WHEN** a weighted session contains one eligible and one unplottable set
- **THEN** only the eligible set affects the value and both count toward the readout

### Requirement: Metrics

Weighted charts SHALL support heaviest load, best set volume and total session volume. Weightless charts SHALL use repetitions.

#### Scenario: Weighted session

- **WHEN** two eligible sets have values 10 × 5 and 12 × 3
- **THEN** the heaviest value is 12, best set volume is 50 and total is 86

#### Scenario: Weightless total

- **WHEN** the session-volume aggregation receives sets of five and eight reps
- **THEN** session volume is thirteen repetitions

### Requirement: Chart response ownership

A chart response SHALL update the readout only while the exercise, preset and metric still match the request.

#### Scenario: Late response

- **WHEN** an earlier chart load returns after a different metric is selected
- **THEN** the outdated data does not replace the current chart
