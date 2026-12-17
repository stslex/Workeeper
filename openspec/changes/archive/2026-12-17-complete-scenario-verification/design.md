# Design

## Context

The evidence tables at `679b66858` list 51 workout and UI cases, 12 data cases, four
platform cases and 27 engineering cases as partial. Coverage measures the assertions
available for a scenario. Execution of those checks is reported separately.

## Goals / Non-Goals

Exercise each unverified condition at its owning layer. Keep external acceptance,
physical-device qualification and human decisions visible. Do not send notifications,
publish releases or modify personal data to test a procedure.

## Decisions

- Drive shared handlers with the existing deterministic stores and inspect actions,
  state and writes. Use the existing Native scenes for rendered state and navigation.
- Verify grouped queries and transactions against Room. Use DataStore across
  generations for persistence and inject failures at the boundary under test.
- Exercise real workflow conditions offline through `WorkflowExpression`.
  Use disposable inputs for failure cases and keep live credentials outside fixtures.
- Two disposable controls exposed gaps in the mutation harness. Restore the exact input
  bytes and reject reuse in the Gradle summary as required by the existing gate rules.
- Restart the installed replacement fixture once while the terminal message is visible.
  Bind both the pre-acknowledgement and post-acknowledgement launches to distinct receipts.
- A manual decision needs a reproducible procedure, observable evidence and a failure
  criterion. A fixture that reads its own expected policy cannot certify a real review.

## Risks / Trade-offs

- A passing simulation can hide a hardware limitation. Name the missing environment
  and retain partial status for any unobserved part of the behavior.
- When a discrepancy appears, preserve the current requirement and report the mismatch
  separately from test additions.
