# Evidence for release automation

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Release cut, Branch guard, Pinned release, Independent retry choices, Delivery order, Secondary artifacts. Keep proposed extensions outside the current contract.

## Decisions

A production retry must retain the dispatch revision. Rechecking the merge candidate immediately before upload protects against changes during verification.

## Evidence

- [.github/workflows/cut_release.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/cut_release.yml)
- [.github/workflows/pr_guard.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/pr_guard.yml)
- [.github/workflows/android_deploy_prod.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/android_deploy_prod.yml)
- [.github/workflows/android_deploy_wear.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/android_deploy_wear.yml)
- [.github/workflows/android_deploy_beta.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/android_deploy_beta.yml)
- [.github/workflows/github_release_apk.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/github_release_apk.yml)
- [.github/workflows/sync_master_to_dev.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/sync_master_to_dev.yml)
- [.github/scripts/test_deploy_retry.py](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/scripts/test_deploy_retry.py)
- [.github/scripts/release_pr_guard.py](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/scripts/release_pr_guard.py)
- [.github/scripts/release_bump_guard.py](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/scripts/release_bump_guard.py)
- [.github/scripts/wear_track_decision.py](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/scripts/wear_track_decision.py)
- [.github/scripts/listing_drift.py](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/scripts/listing_drift.py)
- [fastlane/Fastfile](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/fastlane/Fastfile)

## Risks / Trade-offs

Workflow conditions and offline fixtures establish routing. They provide no authorization to run production or proof that Play accepted an upload.
