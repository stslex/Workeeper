# Design

## Context

The evidence matrix identifies scenarios by capability and title. An automated row needs an
assertion at the layer that owns the outcome. Execution results belong in the PR.

## Goals / Non-Goals

Exercise each gap through a real entry point. Keep unobserved parts of a scenario explicit.
This change does not revise requirements or authorize product fixes.

## Decisions

- Drive handlers, the Store and the navigation host through their public inputs. Reuse the
  shared Kotlin fixtures so assertions cover the production dispatch path.
- Read rows through real DAOs and reopen DataStore files in a new scope. Counting writes
  alone cannot establish what persisted. Use AppRuntimeReplacementTest to observe the exact
  undo reference and count undo creations at the replacement boundary.
- Run the hook with a disposable Git index and inspect actual workflow steps with isolated
  event inputs. Keep release and cache operations offline. Inspect Android build output
  because a source manifest alone misses variant overrides.
- Pair the Native payload probe in `IosTelemetryTest` with a check of both iOS holder
  declarations. The probe alone cannot detect an event sent with only its name. The guard
  accepts the current no-op methods and requires review when a real sink is introduced.

## Risks / Trade-offs

- A simulated host has no physical-device guarantees. Keep the platform and layer visible
  in each evidence row and report environment limits separately.
- A workflow fixture can drift. Derive commands and conditions from the checked-in jobs.
- A mock can hide a regression. Assert state, ordering or recorded effects, and retain
  partial coverage wherever the fixture cannot observe the entire contract.

## Review

Independent reviews covered the workout and backup flows, runtime and storage, and
engineering checks. They led to exact comparisons of persisted sets, a retry after an
ambiguous journal claim, and stricter checks for executable Gradle commands and watch
hardware. The evidence tables distinguish the dispatcher fallback from operating-system
behavior and the submitted workout plan from the plan a later launch reads.
