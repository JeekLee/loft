#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
log=$(mktemp)
trap 'rm -f "$log"' EXIT
if ./gradlew --console=plain --init-script buildSrc/src/testFixtures/realtime-bc-ban.gradle help >"$log" 2>&1; then
    cat "$log"
    echo 'FAIL: support/realtime BC edge accepted' >&2
    exit 1
fi
rg -F ":shared:support:realtime must not depend on :world:world-app ('implementation')" "$log" || { cat "$log"; exit 1; }
echo 'PASS: real module convention rejects support/realtime -> BC'
if ./gradlew --console=plain --init-script buildSrc/src/testFixtures/api-infra-runtime-ban.gradle help >"$log" 2>&1; then
    cat "$log"
    echo 'FAIL: API production runtime infra edge accepted' >&2
    exit 1
fi
rg -F ":world:world-api must not depend on :world:world-infra ('runtimeOnly')" "$log" || { cat "$log"; exit 1; }
echo 'PASS: API production runtime infra edge rejected'
./gradlew --console=plain --init-script buildSrc/src/testFixtures/realtime-api-allow.gradle help >"$log" 2>&1 || { cat "$log"; exit 1; }
echo 'PASS: BC API may depend on support/realtime'
if ./gradlew --console=plain --init-script buildSrc/src/testFixtures/voice-identity-ban.gradle help >"$log" 2>&1; then
    cat "$log"
    echo 'FAIL: voice legacy exception accepted runtimeOnly' >&2
    exit 1
fi
rg -F ":voice:voice-api must not depend on :identity:identity-app ('runtimeOnly')" "$log" || { cat "$log"; exit 1; }
echo 'PASS: voice legacy exception rejects runtimeOnly'
if ./gradlew --console=plain --init-script buildSrc/src/testFixtures/voice-identity-ban.gradle \
    -PvoiceBoundarySource=:playback:playback-api -PvoiceBoundaryConfiguration=implementation help >"$log" 2>&1; then
    cat "$log"
    echo 'FAIL: voice legacy exception accepted another context API' >&2
    exit 1
fi
rg -F ":playback:playback-api must not depend on :identity:identity-app ('implementation')" "$log" || { cat "$log"; exit 1; }
echo 'PASS: voice legacy exception rejects another context API'
if ./gradlew --console=plain --init-script buildSrc/src/testFixtures/project-cycle.gradle verifyProjectDependencyCycles >"$log" 2>&1; then
    cat "$log"
    echo 'FAIL: project SCC accepted' >&2
    exit 1
fi
rg -F 'Project dependency SCCs: [:cycle-a, :cycle-b]' "$log" || { cat "$log"; exit 1; }
echo 'PASS: SCC check rejects a cycle spanning runtimeOnly and testImplementation'
