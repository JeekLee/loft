#!/usr/bin/env bash
set -euo pipefail
repo=$(cd "$(dirname "$0")/../.." && pwd)
fixture=$(mktemp -d)
leak="$repo/apps/server/contexts/playback/playback-api/src/main/java/com/jeeklee/loft/playback/api/controller/ApiDomainLeak.java"
if [[ -e "$leak" ]]; then
    echo "Refusing to overwrite $leak"
    exit 1
fi
trap 'rm -rf "$fixture"; rm -f "$leak"' EXIT
if (cd "$repo/apps/server" && ./gradlew help --init-script "$repo/infra/scripts/fixtures/api-domain-edge.gradle") > "$fixture/result" 2>&1; then
    echo 'FAIL: production API domain dependency was accepted'
    exit 1
fi
if ! rg -F ":playback:playback-api must not depend on :playback:playback-domain ('implementation')" "$fixture/result"; then
    cat "$fixture/result"
    exit 1
fi
echo 'PASS: the actual Gradle boundary plugin rejected the forbidden dependency fixture'
cp "$repo/infra/scripts/fixtures/ApiDomainLeak.java.fixture" "$leak"
if (cd "$repo/apps/server" && ./gradlew :playback:playback-api:compileJava) > "$fixture/result" 2>&1; then
    echo 'FAIL: API source importing a domain type compiled'
    exit 1
fi
if ! rg 'ApiDomainLeak.java:.*error:' "$fixture/result"; then
    cat "$fixture/result"
    exit 1
fi
echo 'PASS: the API compile classpath rejected an actual domain import'
