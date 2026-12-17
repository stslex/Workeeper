# Manual verification of Workeeper contracts

Use these exercises with the [scenario evidence](../openspec/verification/README.md).
Keep the revision, inputs, observations and decision together in the review record.
The steps below describe how to evaluate a claim. They do not record a completed run.
Use disposable data for trials and omit credentials and personal information from evidence.

## Shipping measurement

Read the [Android build contract](../openspec/specs/android-build/spec.md) and take a
navigation trace labelled debug. Ask whether it establishes release performance. The
answer must be no. To assess a shipping claim, identify the installed variant from the
installation log and build metadata. Use `:app:dev:installRelease` on an authorized
test device with a fixed dataset. Record the revision, device, route, cold or warm
state, trace and sample count. Repeat with the same setup for any comparison.
Reject a shipping claim based on debug alone, a mixed sample or an unknown variant.

## Simulator and hardware

Inspect the target and run destination in a successful simulator result and a
device framework link log. Compare with [platform verification](../openspec/specs/platform-verification/spec.md).
Record simulator execution and device linking separately. Neither qualifies a physical
device. For any hardware claim, locate a run of that scenario on the named device
class, OS and build. A missing run leaves that claim open. An installed simulator
test still has a simulator destination.

## Conflicting descriptions

Use the [tag filtering discrepancy](openspec-baseline.md#reconciled-findings) as a
control. Read the [current requirement](../openspec/specs/tags/spec.md) and the older
intersection example. Follow the active list query into both DAOs and inspect the
two union fixtures in [workout evidence](../openspec/verification/workouts.md#tags).
Select A and B against A-only, B-only, both and untagged rows. Expect the first
three once each. Record the decision and the conflicting source. A conclusion
based on the historical example alone fails this check. Escalate unresolved intent
before updating the requirement.

## Proposed behavior

For an active behavior change, save its base revision and the result of
`openspec status --change <name> --json`. Compare the delta and the main scenario
with the base using `git diff <base> -- openspec/specs openspec/changes/<name>`.
Run `git status --short --untracked-files=all` and read each untracked delta directly.
Before implementation and independent review, only the delta should contain the
proposed outcome. For a completed change, match the review, implementation and
verification to the revision that was synced. Flag early promotion or missing evidence
of approval. A verification-only change with no delta cannot exercise this decision.

## Review feedback

Pick one reported defect. Locate the reviewed SHA and reproduce the reported input
there. Record the expected and observed behavior, then match the disposition to
[the review rules](../AGENTS.md#merge-flow--open-it-answer-review-ilya-merges).
Check the chronology of reproduction, classification and fix or explanation.
For a prior decision require its stable anchor. For a rejected claim require
contrary evidence. A resolved thread alone cannot establish that the check happened.

## Changed stack base

Take a dependent PR and record the old and new lower heads. Identify the actual
target branch after any squash. Check `git merge-base --is-ancestor <new-base> <head>`
and inspect the dependent commits and their new parent. Match the required run
records to the new head and base or corresponding merge checkout. A green run
for the old pair cannot qualify the rebased work. Flag missing ancestry, stale
checks or an unexplained difference in the replayed patch.

## Stale repository graph

Choose a graph reference whose path is absent at the reviewed revision. Locate the
symbol and its current caller using `git grep` or `rg`. Record the stale reference,
the live source and the resulting decision. Compare the graph files in the diff
and working tree with their initial state. Reject a conclusion that relies on the
stale path alone or any incidental graph regeneration. Use the
[repository wrapper](graphify.md) for graph queries.

## Green checks without review

For the same PR head inspect check runs, submitted reviews and open threads
separately. Use a green head with an empty review list as the control. Record
that verification passed and approval is outstanding. A quota notice, an automatic
build summary or a review of a different SHA does not establish approval of this
head. Flag any recommendation to merge based solely on a successful run.
