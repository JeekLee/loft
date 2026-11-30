#!/usr/bin/env bash
# Load smokes (docs/load-smoke.md). From the repo root, one smoke per run (each on a fresh server):
#   corepack pnpm load:smoke            world (M2 W9): 50 clients in the hall
#   corepack pnpm load:smoke:studios    studios (M4 S8): 4 studios × 8 + 10 in the corridors
# Starts a throwaway PostgreSQL container (random 127.0.0.1 port, removed on exit), builds the server jar, then
# runs apps/web/playwright.load.config.ts, which starts the jar under the `dev` profile (POST /api/dev/login,
# /actuator/metrics) on a free 127.0.0.1 port and drives LOFT_LOAD_CLIENTS (50) fake clients for
# LOFT_LOAD_SECONDS (60). LOFT_LOAD_REPORT=<file> also writes the JSON numbers there. Needs Docker, Java 21, Node 24.
# Touches neither `pnpm dev` nor production. Not part of `pnpm test`: run it by hand.
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
container="loft-load-db-$$"
auth_redis="loft-load-auth-$$"

cleanup() { docker rm -f "$container" "$auth_redis" >/dev/null 2>&1 || true; }
trap cleanup EXIT

source "$root/infra/scripts/lib/auth-test-dependencies.sh"
start_auth_test_dependencies "$auth_redis"

echo "load-smoke: starting PostgreSQL ($container)..."
docker run -d --rm --name "$container" \
  -e POSTGRES_DB=loft -e POSTGRES_USER=loft -e POSTGRES_PASSWORD=loft \
  -p 127.0.0.1::5432 postgres:17 >/dev/null
for _ in $(seq 1 60); do
  docker exec "$container" pg_isready -h 127.0.0.1 -U loft -d loft -q 2>/dev/null && break
  sleep 1
done
docker exec "$container" pg_isready -h 127.0.0.1 -U loft -d loft -q || { echo "load-smoke: PostgreSQL did not start" >&2; exit 1; }
db_port="$(docker port "$container" 5432/tcp | head -n 1 | sed 's/.*://')"

echo "load-smoke: building the server jar..."
(cd "$root/apps/server" && ./gradlew --console=plain -q :runnable:server:bootJar)
jar="$(ls -t "$root"/apps/server/runnable/server/build/libs/loft-server*.jar 2>/dev/null | grep -v -- '-plain\.jar$' | head -n 1 || true)"
[ -n "$jar" ] || { echo "load-smoke: server jar not found under apps/server/runnable/server/build/libs" >&2; exit 1; }

free_port() { node -e 'const s=require("node:net").createServer().listen(0,"127.0.0.1",()=>{console.log(s.address().port);s.close()})'; }
export LOFT_LOAD_SERVER_PORT="${LOFT_LOAD_SERVER_PORT:-$(free_port)}"
echo "load-smoke: server :$LOFT_LOAD_SERVER_PORT, database :$db_port"

export LOFT_LOAD_DB_URL="jdbc:postgresql://127.0.0.1:$db_port/loft"
export LOFT_LOAD_SERVER_JAR="$jar"
cd "$root/apps/web"
corepack pnpm exec playwright test --config playwright.load.config.ts "$@"
