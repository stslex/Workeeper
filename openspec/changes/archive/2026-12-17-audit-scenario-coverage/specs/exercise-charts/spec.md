# Spec Delta

## ADDED Requirements

### Requirement: Chart response ownership

A chart response SHALL update the readout only while the exercise, preset and metric still match the request.

#### Scenario: Late response

- **WHEN** an earlier chart load returns after a different metric is selected
- **THEN** the outdated data does not replace the current chart
