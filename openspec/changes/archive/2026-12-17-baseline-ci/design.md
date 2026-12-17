# Evidence for continuous integration

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Linux aggregation, Shared cache writes, Apple selection, Mockup protection, Android schedule, Installed Apple checks. Keep proposed extensions outside the current contract.

## Decisions

A fast pull request build and an installed-app test answer different questions. Trigger, checkout revision and selected jobs are part of the evidence.

## Evidence

- [.github/workflows/android_build_unified.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/android_build_unified.yml)
- [.github/workflows/ui_tests.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/ui_tests.yml)
- [.github/workflows/ios_ui_tests.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/ios_ui_tests.yml)
- [.github/workflows/mockup_gate.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/mockup_gate.yml)
- [.github/scripts/test_ios_workflow.py](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/scripts/test_ios_workflow.py)
- [.github/scripts/test_kmp_native_installed_app.py](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/scripts/test_kmp_native_installed_app.py)
- [.github/scripts/test_kmp_native_replacement_trial.py](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/scripts/test_kmp_native_replacement_trial.py)
- [.github/scripts/check_ios_products.sh](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/scripts/check_ios_products.sh)

## Risks / Trade-offs

The schedule depends on the default branch carrying the workflow. Direct dev PRs alone do not provide runtime evidence. See CI documentation for runner setup and manual invocation.
