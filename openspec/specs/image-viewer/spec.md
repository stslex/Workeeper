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
