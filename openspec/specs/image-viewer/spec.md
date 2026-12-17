# image-viewer Specification

## Purpose

Inspect an exercise image full screen and return edit requests to the caller.

## Requirements

### Requirement: Viewer ownership

The viewer SHALL support image transformation and expose replace and remove only to an editable caller.

#### Scenario: Read-only detail

- **WHEN** a saved exercise opens its photo outside edit mode
- **THEN** the viewer permits inspection without offering changes

#### Scenario: Editable viewer

- **WHEN** the user selects Remove or Replace
- **THEN** the viewer returns that request without changing the file

#### Scenario: Back

- **WHEN** the user leaves without a request
- **THEN** the editor receives no edit

### Requirement: Double tap zoom

Double tapping SHALL recenter the image and switch between minimum scale and a zoomed view.

#### Scenario: Zoom in

- **WHEN** the image is at its minimum scale and the user double taps
- **THEN** the image is centered at 2.5 times its original scale

#### Scenario: Reset zoom

- **WHEN** the user double taps a panned image at any scale above the minimum
- **THEN** scale returns to 1 and both offsets return to zero
