#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
log=$(mktemp)
trap 'rm -f "$log"' EXIT
if ./gradlew --console=plain --init-script buildSrc/src/testFixtures/api-domain-ban.gradle help >"$log" 2>&1; then
    cat "$log"
    echo 'FAIL: API domain dependency was accepted' >&2
    exit 1
fi
if ! rg -F ":social:social-api must not depend on :social:social-domain ('implementation')" "$log"; then
    cat "$log"
    exit 1
fi
echo 'PASS: the real Gradle convention rejects the forbidden edge'
if ./gradlew --console=plain --init-script buildSrc/src/testFixtures/api-domain-import.gradle :social:social-api:compileJava >"$log" 2>&1; then
    cat "$log"
    echo 'FAIL: an API class compiled against a hidden domain type' >&2
    exit 1
fi
if ! rg -F 'package com.jeeklee.loft.social.domain.model.common does not exist' "$log"; then
    cat "$log"
    exit 1
fi
echo 'PASS: an API class importing a domain type cannot compile'
