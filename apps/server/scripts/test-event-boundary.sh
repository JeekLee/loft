#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
log=$(mktemp)
trap 'rm -f "$log"' EXIT
check() {
    local source=$1 target=$2
    if ./gradlew --console=plain --init-script buildSrc/src/testFixtures/event-boundary-ban.gradle \
        "-Ploft.eventFixtureSource=$source" "-Ploft.eventFixtureTarget=$target" help >"$log" 2>&1; then
        cat "$log"
        echo "FAIL: forbidden event edge accepted: $source -> $target" >&2
        exit 1
    fi
    if ! rg -F "$source must not depend on $target ('implementation')" "$log"; then cat "$log"; exit 1; fi
    echo "PASS: $source -> $target rejected by real convention"
}
check :social:social-app :shared:support:event
check :shared:support:event :social:social-app
check :shared:support:event :shared:protocol
check :shared:support:event :shared:support:concurrency
