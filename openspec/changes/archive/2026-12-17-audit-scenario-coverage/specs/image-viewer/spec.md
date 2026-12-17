# Spec Delta

## ADDED Requirements

### Requirement: Double tap zoom

Double tapping SHALL recenter the image and switch between minimum scale and a zoomed view.

#### Scenario: Zoom in

- **WHEN** the image is at its minimum scale and the user double taps
- **THEN** the image is centered at 2.5 times its original scale

#### Scenario: Reset zoom

- **WHEN** the user double taps a panned image at any scale above the minimum
- **THEN** scale returns to 1 and both offsets return to zero
