# tags Specification

## Purpose

Organize templates and exercises using reusable names and optional filters.

## Requirements

### Requirement: Tag identity

Editors SHALL reuse a matching SQLite NOCASE tag and avoid duplicate selection.

#### Scenario: Late creation

- **WHEN** the created tag resolves to an already selected identity
- **THEN** the editor retains one chip for it

#### Scenario: Exercise limit

- **WHEN** ten tags are already selected in an exercise draft
- **THEN** adding another is refused and the limit is surfaced

### Requirement: Orphan pruning

Saving an exercise SHALL remove unused tags after updating links in the same transaction.

#### Scenario: Last exercise link

- **WHEN** a saved edit removes the last exercise link to a tag
- **THEN** the tag survives if a training still references it and otherwise disappears

### Requirement: Any matching tag

Both libraries SHALL return an item once if it has any selected tag and remove the restriction when no tags are selected.

#### Scenario: Disjoint matches

- **WHEN** one item has only A and another only B and both tags are selected
- **THEN** both items qualify

#### Scenario: Overlapping matches

- **WHEN** a single item carries both selected tags
- **THEN** only one row appears

#### Scenario: Clear

- **WHEN** the user clears all filters
- **THEN** the full eligible list returns

### Requirement: Training tag cleanup

Saving a training through the template editor SHALL prune tags that lose their last link while retaining tags used by exercises.

#### Scenario: Shared tag after editing

- **WHEN** a training removes both its private tag and a tag also assigned to an exercise
- **THEN** the private tag disappears and the shared tag remains available
