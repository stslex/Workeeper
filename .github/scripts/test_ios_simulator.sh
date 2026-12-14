#!/usr/bin/env bash
# Exercise the lifetime wrapper on Linux without accessing CoreSimulator.
set -euo pipefail

if [[ "${1:-}" == probe ]]; then
    trace=$2
    failure=$3
    xcrun() {
        echo "$2" >> "$trace"
        case "$2" in
            list) echo '{"runtimes":[{"identifier":"runtime.iOS-26","isAvailable":true,"version":"26.5"}]}' ;;
            create) echo owned ;;
            boot|bootstatus)
                test "$3" = owned
                test -z "${SIMCTL_CHILD_WORKEEPER_INSTALL_EPOCH_LAUNCH:-}"
                test -z "${SIMCTL_CHILD_WORKEEPER_INSTALL_EPOCH_NONCE:-}"
                if [[ "$failure" == "$2" ]]; then exit 17; fi
                ;;
            shutdown) return 1 ;;
            delete) test "$3" = owned ;;
            *) exit 2 ;;
        esac
    }
    source "$(dirname "$0")/with_ios_simulator.sh" > /dev/null
    test "$WORKEEPER_DATABASE_TEST_SIMULATOR" = owned
    test -n "$WORKEEPER_INSTALL_EPOCH_NONCE"
    test "$SIMCTL_CHILD_WORKEEPER_INSTALL_EPOCH_NONCE" = "$WORKEEPER_INSTALL_EPOCH_NONCE"
    test "$SIMCTL_CHILD_WORKEEPER_INSTALL_EPOCH_LAUNCH" = full-suite
    if [[ "$failure" == suite ]]; then exit 17; fi
    exit 0
fi

trace="$(mktemp)"
trap 'rm -f -- "$trace"' EXIT
for failure in none boot bootstatus suite; do
    : > "$trace"
    status=0
    bash "$0" probe "$trace" "$failure" || status=$?
    expected=17
    if [[ "$failure" == none ]]; then expected=0; fi
    test "$status" -eq "$expected"
    test "$(tail -2 "$trace")" = $'shutdown\ndelete'
done
echo "Simulator lifetime controls passed"
