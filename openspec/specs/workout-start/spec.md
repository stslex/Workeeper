# workout-start Specification

## Purpose

Open a workout from a template, an individual exercise or a blank start without losing an existing session.

## Requirements

### Requirement: Template selection

Home and training detail SHALL resolve the requested template against the active session before starting.

#### Scenario: First start

- **WHEN** the user starts a template without an active session
- **THEN** the live workout opens for that template

#### Scenario: Same template

- **WHEN** the active session already belongs to that template
- **THEN** its existing session resumes without a prompt or a new row

### Requirement: Blank workout

The empty training library SHALL offer a blank workout only after confirming that no session is active.

#### Scenario: Unknown activity

- **WHEN** the active-session query is pending or reports a session
- **THEN** the blank-start action is hidden

#### Scenario: Ready to start

- **WHEN** the unfiltered library is empty and no session is active
- **THEN** the user can create a template or open a workout without one

### Requirement: Quick Start from Home

Choosing Start blank in the Home picker SHALL close the picker and start an unnamed ad hoc session.

#### Scenario: Empty draft

- **WHEN** the user chooses Start blank from Home
- **THEN** the new workout has no exercises and no template to edit

### Requirement: Track Now

Starting from exercise detail SHALL create an ad hoc workout for the selected exercise when free to start.

#### Scenario: Single exercise

- **WHEN** the user chooses Track Now with no active workout
- **THEN** the new workout opens with that exercise and uses its name or the localized default if blank
