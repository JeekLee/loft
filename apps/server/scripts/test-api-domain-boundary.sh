#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
log=$(mktemp)
trap 'rm -f "$log"' EXIT
contexts=(identity studio social notification moderation bulletin playback track voice world)
if (( $# )); then contexts=("$@"); fi
for context in "${contexts[@]}"; do
    if [[ ! -d "buildSrc/src/testFixtures/api-domain-import/$context" ]]; then
        echo "Unknown fixture context: $context" >&2
        exit 1
    fi
    args=(--console=plain "-Ploft.apiDomainFixtureContext=$context")
    if ./gradlew "${args[@]}" --init-script buildSrc/src/testFixtures/api-domain-ban.gradle help >"$log" 2>&1; then
        cat "$log"
        echo "FAIL: $context API domain dependency was accepted" >&2
        exit 1
    fi
    if ! rg -F ":$context:$context-api must not depend on :$context:$context-domain ('implementation')" "$log"; then
        cat "$log"
        exit 1
    fi
    echo "PASS: $context real Gradle convention rejects the forbidden edge"
    if ./gradlew "${args[@]}" --init-script buildSrc/src/testFixtures/api-domain-import.gradle ":$context:$context-api:compileJava" >"$log" 2>&1; then
        cat "$log"
        echo "FAIL: $context API class compiled against a hidden domain type" >&2
        exit 1
    fi
    if ! rg -F "package com.jeeklee.loft.$context.domain" "$log"; then
        cat "$log"
        exit 1
    fi
    echo "PASS: $context API class importing a domain type cannot compile"
done
