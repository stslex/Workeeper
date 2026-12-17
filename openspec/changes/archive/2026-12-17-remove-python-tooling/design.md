# Design

## Context

The base contains 37 Python files. The first verification pass added five and
the work on partial scenarios introduced two more. Build inputs, recovery checks,
release steps, developer hooks and documentation reference these entry points.

## Goals / Non-Goals

Preserve the checks, negative controls and platform distinctions while removing
Python from repository-owned execution paths. Preserve archived commands as
historical evidence. Third-party tools installed outside the project are out of scope.

## Decisions

- Generate Native schema fixtures in Gradle from the tracked Room exports. Compare
  the raw schema content, Git blob IDs and Room identity hashes before retiring the
  generator. Keep source-set and Native task ownership unchanged.
- Keep checks that precede Gradle resolution or run inside an independent workflow
  runnable in that environment. Bootstrapping the full Android build to validate
  an OpenSpec table or compute a cache key creates a circular dependency.
- Run source, privacy, APK and telemetry checks in the standalone Kotlin build
  under `lint-rules/project-checks`. Keep the tests independent of Android configuration.
- Run OpenSpec checks in Node alongside the CLI. Use the existing Ruby toolchain
  for Fastlane, Xcode, ADB, Git and browser helpers, including workflow tests.
  Run the Wear evidence parser through the existing Gradle task and retain its
  JUnit report. Use the version catalog for Kotlin and JUnit.
- Use the existing release fixtures and locally simulated dispatch inputs. Keep
  production credentials and writes out of tests. Prove refusal paths and validate
  the exact artifacts at the point where CI consumes them.
- Use an inventory of previous commands to update consumers, including the live
  scenario evidence. Preserve separate checks for process launches, installation
  identity, compiler failure, cancelled work and cleanup.

## Risks / Trade-offs

Changes in parsing, timeouts, command quoting, result formats and error codes can
silently weaken gates. Compare outputs and use failing inputs as controls. Record
external or hardware acceptance separately from the executable checks.
