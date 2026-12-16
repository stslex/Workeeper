#!/usr/bin/env bash
# Source in a dedicated Bash step so the EXIT trap owns the entire simulator lifetime.
set -euo pipefail

runtime="$(xcrun simctl list runtimes -j | python3 -c '
import json, sys
ios = (r for r in json.load(sys.stdin)["runtimes"] if r.get("isAvailable") and ".iOS-" in r["identifier"])
print(max(ios, key=lambda r: tuple(map(int, r["version"].split("."))))["identifier"])
')"
nonce="$(python3 -c 'import uuid; print(uuid.uuid4())')"
device="$(xcrun simctl create "Workeeper-${GITHUB_RUN_ID:-local}-$nonce" com.apple.CoreSimulator.SimDeviceType.iPhone-17-Pro "$runtime")"
trap 'xcrun simctl shutdown "$device" 2>/dev/null || true; xcrun simctl delete "$device"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
printf 'Owned simulator %s on %s\n' "$device" "$runtime"
xcrun simctl boot "$device"
xcrun simctl bootstatus "$device" -b

# Setting SIMCTL_CHILD_* during boot can pin the suite launch ID across later spawns.
export WORKEEPER_DATABASE_TEST_SIMULATOR="$device"
export WORKEEPER_INSTALL_EPOCH_NONCE="$nonce"
export SIMCTL_CHILD_WORKEEPER_INSTALL_EPOCH_NONCE="$nonce"
export SIMCTL_CHILD_WORKEEPER_INSTALL_EPOCH_LAUNCH=full-suite
