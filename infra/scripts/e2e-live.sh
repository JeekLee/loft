#!/usr/bin/env bash
# Live end-to-end run (Playwright against the real server). From the repo root:
#   corepack pnpm e2e:live [playwright args...]      (e.g. --headed, --debug, a spec path)
# Use CHOKIDAR_USEPOLLING=true on hosts with limited inotify. The UI has one mode.
# Starts a throwaway PostgreSQL container (random 127.0.0.1 port, removed on exit) and a throwaway LiveKit
# (livekit-server v1.13.11 --dev on host networking, bound to 127.0.0.1 on free ports, an API key/secret generated
# for this run and never printed, removed on exit; its clients get a loopback STUN responder, never public STUN), builds the server
# jar, then runs apps/web/playwright.live.config.ts, which starts the server under the `e2e` Spring profile
# (POST /api/dev/login instead of Google) and Vite, each on a free 127.0.0.1 port (override with
# LOFT_E2E_SERVER_PORT / LOFT_E2E_WEB_PORT). LOFT_E2E_SERVER_LOGS=1 shows the server log. Needs Docker, Java 21,
# Node 24.
# Defaults are the shipped configuration (voice and perform on) with the fake SoundCloud provider; opt-ins
# (LOFT_E2E_SOUNDCLOUD_REAL=1, LOFT_PERFORM_LOAD=true, LOFT_PERFORM_DIAGNOSTICS=true, ...) are in apps/web/e2e/live/README.md.
# Touches neither `pnpm dev` (8080/5173, infra/.env) nor production.
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
container="loft-e2e-db-$$"
auth_redis="loft-e2e-auth-$$"
livekit="loft-e2e-livekit-$$"
livekit_dir="$(mktemp -d)"
stun_pid=""

cleanup() {
  [ -z "$stun_pid" ] || kill "$stun_pid" 2>/dev/null || true
  docker rm -f "$container" "$auth_redis" "$livekit" >/dev/null 2>&1 || true
  rm -rf "$livekit_dir"
}
trap cleanup EXIT

source "$root/infra/scripts/lib/auth-test-dependencies.sh"
start_auth_test_dependencies "$auth_redis"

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

free_port() { node -e 'const s=require("node:net").createServer().listen(0,"127.0.0.1",()=>{console.log(s.address().port);s.close()})'; }
free_udp_port() { node -e 'const s=require("node:dgram").createSocket("udp4");s.bind(0,"127.0.0.1",()=>{console.log(s.address().port);s.close()})'; }

# LiveKit (M3 V9). Host networking so the ICE candidate it advertises (127.0.0.1:<udp>) is the port the browser
# reaches: a -p mapping would advertise the container port instead. Signal and UDP are bound to 127.0.0.1 only and
# ICE/TCP is off (see the config comments).
lk_port="$(free_port)"; lk_udp_port="$(free_udp_port)"
# Loopback STUN (ruling T25): with no rtc.stun_servers LiveKit hands its clients public STUN (Twilio, Google), so every
# run reached the internet. The run's own responder answers Binding requests instead; nothing opts back into public STUN.
node "$root/infra/scripts/lib/stun-responder.mjs" >"$livekit_dir/stun-port" &
stun_pid=$!
for _ in $(seq 1 50); do [ -s "$livekit_dir/stun-port" ] && break; sleep 0.1; done
stun_port="$(head -n 1 "$livekit_dir/stun-port")"
[ -n "$stun_port" ] || { echo "e2e-live: the loopback STUN responder did not start" >&2; exit 1; }
cat >"$livekit_dir/livekit.yaml" <<YAML
port: $lk_port
bind_addresses: ["127.0.0.1"]
rtc:
  # ICE/TCP off: LiveKit binds it on every address (rtc.interfaces does not apply to it).
  tcp_port: 0
  udp_port: $lk_udp_port
  node_ip: 127.0.0.1
  use_external_ip: false
  # UDP mux on the loopback interface only (without these it binds every non-loopback interface: LAN, docker
  # bridges). Checked with ss -lnu / ss -lnt: signal 127.0.0.1:<port>, UDP 127.0.0.1:<udp>, no TCP.
  enable_loopback_candidate: true
  interfaces:
    includes: [lo]
  # Handed to clients as their only ICE server (and unused by LiveKit itself: use_external_ip is false).
  stun_servers: ["127.0.0.1:$stun_port"]
YAML
chmod 0644 "$livekit_dir/livekit.yaml"
# Per-run credentials: exported (never echoed) and handed to docker by name only, so they are not on any command line.
LOFT_VOICE_LIVEKIT_API_KEY="e2e$(od -An -N8 -tx1 /dev/urandom | tr -d ' \n')"
LOFT_VOICE_LIVEKIT_API_SECRET="$(od -An -N32 -tx1 /dev/urandom | tr -d ' \n')"
export LOFT_VOICE_LIVEKIT_API_KEY LOFT_VOICE_LIVEKIT_API_SECRET
export LOFT_E2E_LIVEKIT_CONTAINER="$livekit"
export LOFT_VOICE_LIVEKIT_URL="ws://127.0.0.1:$lk_port"
export LIVEKIT_KEYS="$LOFT_VOICE_LIVEKIT_API_KEY: $LOFT_VOICE_LIVEKIT_API_SECRET"
echo "e2e-live: starting LiveKit ($livekit)..."
docker run -d --rm --name "$livekit" --network host -e LIVEKIT_KEYS \
  -v "$livekit_dir/livekit.yaml:/etc/livekit.yaml:ro" \
  livekit/livekit-server:v1.13.11 --dev --config /etc/livekit.yaml >/dev/null
unset LIVEKIT_KEYS
for _ in $(seq 1 60); do
  curl -fsS "http://127.0.0.1:$lk_port/" >/dev/null 2>&1 && break
  sleep 0.5
done
curl -fsS "http://127.0.0.1:$lk_port/" >/dev/null 2>&1 || { echo "e2e-live: LiveKit did not start" >&2; docker logs "$livekit" 2>&1 | tail -n 20 >&2; exit 1; }

echo "e2e-live: building the server jar..."
(cd "$root/apps/server" && ./gradlew --console=plain -q :runnable:server:bootJar)
# The jar bootJar just wrote (newest), never a leftover from an older version name.
jar="$(ls -t "$root"/apps/server/runnable/server/build/libs/loft-server*.jar 2>/dev/null | grep -v -- '-plain\.jar$' | head -n 1 || true)"
[ -n "$jar" ] || { echo "e2e-live: server jar not found under apps/server/runnable/server/build/libs" >&2; exit 1; }

export LOFT_E2E_SERVER_PORT="${LOFT_E2E_SERVER_PORT:-$(free_port)}"
export LOFT_E2E_WEB_PORT="${LOFT_E2E_WEB_PORT:-$(free_port)}"
echo "e2e-live: server :$LOFT_E2E_SERVER_PORT, web :$LOFT_E2E_WEB_PORT, database :$db_port, livekit :$lk_port (udp $lk_udp_port, stun $stun_port)"

export LOFT_E2E_DB_URL="jdbc:postgresql://127.0.0.1:$db_port/loft"
export LOFT_E2E_SERVER_JAR="$jar"
cd "$root/apps/web"
corepack pnpm exec playwright test --config playwright.live.config.ts "$@"
