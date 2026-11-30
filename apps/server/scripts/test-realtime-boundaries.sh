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
for configuration in implementation runtimeOnly; do
    if ./gradlew --console=plain --init-script buildSrc/src/testFixtures/voice-identity-ban.gradle \
        -PvoiceBoundaryConfiguration="$configuration" help >"$log" 2>&1; then
        cat "$log"
        echo "FAIL: voice API accepted identity application in $configuration" >&2
        exit 1
    fi
    rg -F ":voice:voice-api must not depend on :identity:identity-app ('$configuration')" "$log" || { cat "$log"; exit 1; }
    echo "PASS: voice API rejects identity application in $configuration"
done
for configuration in implementation runtimeOnly testImplementation; do
    if ./gradlew --console=plain --init-script buildSrc/src/testFixtures/notification-social-ban.gradle \
        -PnotificationBoundaryConfiguration="$configuration" help >"$log" 2>&1; then
        cat "$log"
        echo "FAIL: notification infrastructure accepted social application in $configuration" >&2
        exit 1
    fi
    rg -F ":notification:notification-infra must not depend on :social:social-app ('$configuration')" "$log" || { cat "$log"; exit 1; }
    echo "PASS: notification infrastructure rejects social application in $configuration"
done
for context in studio social notification bulletin track; do
    for configuration in implementation runtimeOnly; do
        if ./gradlew --console=plain --init-script buildSrc/src/testFixtures/user-deleted-identity-ban.gradle \
            -PdeletionBoundaryContext="$context" -PdeletionBoundaryConfiguration="$configuration" help >"$log" 2>&1; then
            cat "$log"
            echo "FAIL: $context infrastructure accepted identity application in $configuration" >&2
            exit 1
        fi
        rg -F ":$context:$context-infra must not depend on :identity:identity-app ('$configuration')" "$log" || { cat "$log"; exit 1; }
        echo "PASS: $context infrastructure rejects identity application in $configuration"
    done
done
if ./gradlew --console=plain --init-script buildSrc/src/testFixtures/project-cycle.gradle verifyProjectDependencyCycles >"$log" 2>&1; then
    cat "$log"
    echo 'FAIL: project SCC accepted' >&2
    exit 1
fi
rg -F 'Project dependency SCCs: [:cycle-a, :cycle-b]' "$log" || { cat "$log"; exit 1; }
echo 'PASS: SCC check rejects a cycle spanning runtimeOnly and testImplementation'
