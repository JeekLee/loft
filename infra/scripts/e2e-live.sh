#!/usr/bin/env bash
# Live end-to-end run (Playwright against the real server). From the repo root:
#   corepack pnpm e2e:live [playwright args...]      (e.g. --headed, --debug, a spec path)
# Starts a throwaway PostgreSQL container (random 127.0.0.1 port, removed on exit), builds the server
# jar, then runs apps/web/playwright.live.config.ts, which starts the server under the `e2e` Spring profile
# (POST /api/dev/login instead of Google) and Vite, each on a free 127.0.0.1 port (override with
# LOFT_E2E_SERVER_PORT / LOFT_E2E_WEB_PORT). LOFT_E2E_SERVER_LOGS=1 shows the server log. Needs Docker, Java 21,
# Node 24.
# Touches neither `pnpm dev` (8080/5173, infra/.env) nor production.
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
container="loft-e2e-db-$$"

cleanup() { docker rm -f "$container" >/dev/null 2>&1 || true; }
trap cleanup EXIT

echo "e2e-live: starting PostgreSQL ($container)..."
docker run -d --rm --name "$container" \
  -e POSTGRES_DB=loft -e POSTGRES_USER=loft -e POSTGRES_PASSWORD=loft \
  -p 127.0.0.1::5432 postgres:17 >/dev/null
for _ in $(seq 1 60); do
  # Over TCP: the image's init-phase server listens on the Unix socket only, then restarts.
  docker exec "$container" pg_isready -h 127.0.0.1 -U loft -d loft -q 2>/dev/null && break
  sleep 1
done
docker exec "$container" pg_isready -h 127.0.0.1 -U loft -d loft -q || { echo "e2e-live: PostgreSQL did not start" >&2; exit 1; }
db_port="$(docker port "$container" 5432/tcp | head -n 1 | sed 's/.*://')"

echo "e2e-live: building the server jar..."
(cd "$root/apps/server" && ./gradlew --console=plain -q :runnable:server:bootJar)
# The jar bootJar just wrote (newest), never a leftover from an older version name.
jar="$(ls -t "$root"/apps/server/runnable/server/build/libs/loft-server*.jar 2>/dev/null | grep -v -- '-plain\.jar$' | head -n 1 || true)"
[ -n "$jar" ] || { echo "e2e-live: server jar not found under apps/server/runnable/server/build/libs" >&2; exit 1; }

free_port() { node -e 'const s=require("node:net").createServer().listen(0,"127.0.0.1",()=>{console.log(s.address().port);s.close()})'; }
export LOFT_E2E_SERVER_PORT="${LOFT_E2E_SERVER_PORT:-$(free_port)}"
export LOFT_E2E_WEB_PORT="${LOFT_E2E_WEB_PORT:-$(free_port)}"
echo "e2e-live: server :$LOFT_E2E_SERVER_PORT, web :$LOFT_E2E_WEB_PORT, database :$db_port"

export LOFT_E2E_DB_URL="jdbc:postgresql://127.0.0.1:$db_port/loft"
export LOFT_E2E_SERVER_JAR="$jar"
cd "$root/apps/web"
corepack pnpm exec playwright test --config playwright.live.config.ts "$@"
