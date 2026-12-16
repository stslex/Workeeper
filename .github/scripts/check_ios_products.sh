#!/usr/bin/env bash
set -euo pipefail

products=${1:?expected Xcode Build/Products}
framework=${2:?expected WorkeeperKit.framework}
build="$products/Debug-iphonesimulator"
app="$build/Workeeper.app"
runner="$build/WorkeeperUITests-Runner.app"
for binary in "$framework/WorkeeperKit" "$app/Workeeper" \
    "$app/PlugIns/WorkeeperTests.xctest/WorkeeperTests" "$runner/WorkeeperUITests-Runner" \
    "$runner/PlugIns/WorkeeperUITests.xctest/WorkeeperUITests"; do
    test -f "$binary"
    test -s "$binary"
    printf 'Built %s\n' "$binary"
done

shopt -s nullglob dotglob
plans=( "$products"/*.xctestrun )
test "${#plans[@]}" -eq 1
test -f "${plans[0]}"
test ! -L "${plans[0]}"
test -s "${plans[0]}"
printf 'Test plan %s\n' "${plans[0]}"
