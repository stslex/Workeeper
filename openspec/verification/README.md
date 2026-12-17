# Scenario evidence

Find a capability in the [contract index](../coverage.md), then look up its scenario by title.
Each section links to the current requirements. Follow the file link in a row and search for
the adjacent test name, assertion or procedure. For example, the
[history tests](workouts.md#session-history) check both rollback after an edit fails and
the order displayed after a set moves.

| Area | Includes |
| --- | --- |
| [Workouts and application screens](workouts.md) | Libraries, live sessions, history, progress, settings and shared UI |
| [Data and runtime](data.md) | Storage, replacement, backup, recovery and diagnostics |
| [Platform services](platforms.md) | Android and iOS hosts, Wear UI, transport and cache |
| [Engineering and delivery](engineering.md) | Architecture, build checks, CI, releases and contributor workflow |

## Reading the classifications

| Coverage | Meaning |
| --- | --- |
| Automated | A test or executable guard directly checks the outcome at the relevant layer. Equivalent inputs can exercise the same rule. |
| Partial | A check covers part of the outcome, a nearby case or a manual procedure. The last column identifies the remaining check. |
| Gap | The audit found no relevant check. The last column describes a test to add. |

These labels describe the evidence found in the repository. They say nothing about the result
of a particular run. A host test cannot establish physical phone or watch behavior. A test of
a navigation event can establish the requested route, while persistence across a restart
requires evidence from storage. Use the PR and CI results for execution evidence.

The audit followed production paths back to the original specs, examined test assertions and
added missing scenarios in the same change. The [verification notes](../../documentation/openspec-baseline.md)
record discrepancies and checks that still need a decision. A gap alone does not establish a defect.

Follow the [manual acceptance procedures](../../documentation/openspec-acceptance.md) for
decisions that depend on the review record, build provenance or hardware evidence.
A documented procedure stays partial until an executable check covers the outcome.

## Maintaining a row

1. Use the existing area table or add a capability section following its neighbors. The key is
   the capability path and exact scenario title. Keep scenario titles unique inside a capability.
2. Read the assertion and its setup. Cite a repository-relative Markdown link from this directory
   to the file, followed by a searchable literal in backticks. Use the full test name when possible.
   Keep each row on one line and choose a title and literal without a vertical bar.
3. Use an em dash in the evidence column for a gap. State the observable result to verify.
   When a fixture or platform covers only part of the outcome, name the untested part.
4. Update the row with the synced main spec. Leave active proposals out of the tables. Reassess
   the status if a test is weakened, removed or renamed, even when the scenario stays the same.
5. Run `node --test .github/scripts/test_check_openspec.mjs` and `node .github/scripts/check_openspec.mjs`
   at the repository root. The checker uses the OpenSpec CLI to enumerate current scenarios.
   It checks the correspondence, status, file and literal. Human review still determines
   whether the assertion supports the claim.
