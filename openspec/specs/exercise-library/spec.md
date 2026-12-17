# exercise-library Specification

## Purpose

Find reusable exercises and act on several records without changing historical sessions.

## Requirements

### Requirement: Visible catalog

The exercise library SHALL page active reusable exercises by SQLite NOCASE name with session and linked training counts.

#### Scenario: Hidden entries

- **WHEN** a regular exercise, an archived exercise and a temporary exercise exist
- **THEN** only the regular exercise appears

#### Scenario: Activity statistics

- **WHEN** a finished session contains a skipped occurrence
- **THEN** that occurrence contributes no session credit

### Requirement: Page states

The library SHALL distinguish first load, failed initial load, empty results and failure to extend an existing list.

#### Scenario: Append error

- **WHEN** another page fails after rows appeared
- **THEN** the earlier rows remain visible with a loading error

#### Scenario: Filtered empty

- **WHEN** no exercise matches the active tags
- **THEN** clearing the filters is available

### Requirement: Selection

Long press SHALL start selection and subsequent item toggles SHALL change membership instead of opening details.

#### Scenario: Batch action

- **WHEN** the user invokes the selection action
- **THEN** confirmation precedes archival and exercises linked to active templates are protected

#### Scenario: Dismissal

- **WHEN** the user exits selection
- **THEN** normal item navigation resumes

### Requirement: Empty selection results

While selection is active, an empty result SHALL retain the selection count and offer Clear filter only if a tag filter is applied.

#### Scenario: Hidden selected exercises

- **WHEN** a tag filter leaves no visible exercises in selection mode
- **THEN** the selection count and Clear filter are displayed together
