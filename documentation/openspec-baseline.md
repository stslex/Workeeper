# OpenSpec baseline verification

The [contract index](../openspec/coverage.md) maps current capabilities to their original
designs, test references and limitations. The import used the tree at
[9026bab35](https://github.com/stslex/Workeeper/commit/9026bab35a8112a1ab891c4ff159e573dab9ce58).
Product and platform behavior did not change in this import. The OpenSpec process, validation job
and agent setup are new. The engineering records cover both the existing project and that addition.

## How to read the evidence

Each baseline design lists the primary source and relevant tests for a group of requirements.
Those references establish the scope of the reading, not a one-to-one mapping from every scenario
to a passing automated case. The import reviewed reachable code paths, sampled tests and recorded
differences from earlier plans. New behavior still needs an approved change. Historical documents
retain their original decisions and execution records, including outdated status headings.

The application verification runs belong to the PR. Treat a host unit test, a simulator run, an
installed-app test, device-target linking and a physical-device trial as distinct evidence.

The [scenario matrix](../openspec/verification/README.md) records the later source audit.
It distinguishes automated checks from partial evidence and gaps for each current scenario.
The original import remains available in the 40 baseline archives.

## Reconciled findings

| Subject | Observation and disposition |
| --- | --- |
| [Tag filtering](../openspec/specs/tags/spec.md) | The historical intersection example in exercises.md conflicts with the later v2.0 decision. The current statistics query uses any selected tag. A local in-memory SQLite probe using its SELECT with A, B, AB, archived and temporary fixtures returned A, B and AB once each. |
| [Personal records](../openspec/specs/personal-records/spec.md) | The record query requires a finished session with a timestamp. It has no skipped-exercise predicate. With a 50 kg ordinary set and a 70 kg set retained on a skipped exercise, the actual SELECT, eligibility and ordering fragments returned 70 kg. Changing that session to in-progress returned 50 kg. Both probes exercised SQLite in memory, outside Room. |
| [Plan replacement](../openspec/specs/workout-completion/spec.md) | LiveWorkoutInteractorImpl.finishSession replaces a nonempty plan with the positive-repetition sets even if shorter. The grow-only PlanUpdateRule has standalone tests but no production caller at this revision. |
| [Platform boundary](../openspec/specs/ios-replacement/spec.md) | The Phase 9 proposal heading predates IosReplacement and its recovery tests. Internal replacement exists. The Settings backup handler is unavailable on iOS. |
| [Wear controller](../openspec/specs/wear-controller/spec.md) | The protocol supports selecting targets and changing skip state. The Store and controller do not expose all actions in the Phase 2 exercise-list proposal. |
| [Architecture](../openspec/specs/feature-boundaries/spec.md) | The use-case convention applies to new orchestration. Existing direct orchestration in SingleTrainingInteractorImpl.archive and LiveWorkoutInteractorImpl.loadSession is recorded as drift. |
| [Local hook](../openspec/specs/static-analysis/spec.md) | The staged ACMR Kotlin selector runs Detekt and exits before Lint. Agent entry points now agree on that condition. |
| [Mutation controls](../openspec/specs/test-evidence/spec.md) | The required byte preservation is stronger than the current [harness](mockups/mutation_harness.py) check. An isolated probe of `case` interrupted the first subprocess call after editing a disposable UTF-8 file. LF input was byte-identical after cleanup. CRLF input became LF and the decoded-text assertion still passed. No repository file or Gradle process was used for this probe. Preserve the byte requirement and track the discrepancy. |

## Separate verification backlog

These checks remain distinct from the baseline. They are not claims of confirmed defects.

| Area | Follow-up and decision needed |
| --- | --- |
| History | Reproduce the retained skipped set through a complete workout, then decide whether historical records and the finish summary should share skip eligibility. |
| Plan persistence | The [finish test](../openspec/verification/workouts.md#workout-completion) checks the single replacement set submitted to storage. Verify the exact plan after reopening the workout. Test editing a detached exercise in a template workout where the template update may match no row. |
| Android media | Replace a saved attachment, then reject the database save for a duplicate name. Compare the old bytes as well as the database reference. The staged removal test does not cover replacement. |
| iOS | Qualify camera, library and a complete workout on physical hardware. Keep signing, TestFlight and App Store acceptance separate. |
| Wear | Qualify the paired physical devices, notification availability and timeouts. Wire tests and UI fixtures cannot establish real link performance. |
| Visual checks | Audit independent golden-gate attachment and nested images before relying on coverage for a newly added module. |
| Mutation harness | Add CRLF and interrupted-run fixtures and verify restoration against the original bytes. Use an independent byte snapshot for non-LF files until this is addressed. |

See [technical debt](tech-debt.md) for the existing register. No backlog item grants
implementation, merge or release approval.
