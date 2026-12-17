#!/usr/bin/env bash
# Source in a dedicated Bash step so the EXIT trap owns the entire simulator lifetime.
set -euo pipefail

runtime="$(xcrun simctl list runtimes -j | ruby -rjson -e '
available = JSON.parse(STDIN.read).fetch("runtimes").select do |runtime|
  runtime["isAvailable"] && runtime.fetch("identifier").include?(".iOS-")
end
latest = available.max_by { |runtime| runtime.fetch("version").split(".").map { |part| Integer(part, 10) } }
abort "No available iOS runtime" unless latest
puts latest.fetch("identifier")
')"
nonce="$(ruby -rsecurerandom -e 'puts SecureRandom.uuid')"
device="$(xcrun simctl create "Workeeper-${GITHUB_RUN_ID:-local}-$nonce" com.apple.CoreSimulator.SimDeviceType.iPhone-17-Pro "$runtime")"
trap 'xcrun simctl shutdown "$device" 2>/dev/null || true; xcrun simctl delete "$device" 2>/dev/null || true' EXIT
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
