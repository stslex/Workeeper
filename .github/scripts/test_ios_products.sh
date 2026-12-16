#!/usr/bin/env bash
set -euo pipefail

root="$(mktemp -d)"
trap 'rm -rf -- "$root"' EXIT
build="$root/Debug-iphonesimulator"
app="$build/Workeeper.app"
runner="$build/WorkeeperUITests-Runner.app"
framework="$root/WorkeeperKit.framework"
mkdir -p "$framework" "$app/PlugIns/WorkeeperTests.xctest" "$runner/PlugIns/WorkeeperUITests.xctest"
for binary in "$framework/WorkeeperKit" "$app/Workeeper" \
    "$app/PlugIns/WorkeeperTests.xctest/WorkeeperTests" "$runner/WorkeeperUITests-Runner" \
    "$runner/PlugIns/WorkeeperUITests.xctest/WorkeeperUITests"; do
    echo fixture > "$binary"
done

check_products() {
    # Run the real script in a separate shell. A successful trailing command must not hide a failure.
    bash -e -c 'bash "$1" "$2" "$3"; echo accepted' _ "$(dirname "$0")/check_ios_products.sh" "$root" "$framework" > /dev/null
}

reject() {
    if check_products; then
        echo "Unexpected success for $1" >&2
        exit 1
    fi
}

reject "zero plans"
touch "$root/one.xctestrun"
reject "empty plan"
echo fixture > "$root/one.xctestrun"
check_products
echo fixture > "$root/two.xctestrun"
reject "two plans"
mv "$root/two.xctestrun" "$root/.two.xctestrun"
reject "hidden second plan"
mv "$root/.two.xctestrun" "$root/other"
ln -sf "$root/other" "$root/one.xctestrun"
reject "symlink"
mv -f "$root/other" "$root/one.xctestrun"
check_products
: > "$framework/WorkeeperKit"
reject "empty framework"
echo "Xcode product controls passed"
