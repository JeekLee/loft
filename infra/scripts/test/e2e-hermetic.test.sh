#!/usr/bin/env bash
# M21 X: e2e-hermetic.sh builds a no-network, caller-uid container run, passes Playwright args/env through, and
# always removes its container (normal exit, failure, TERM). Uses a fake `docker` on PATH; Docker is not needed.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
script="$here/../e2e-hermetic.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

fail() { echo "FAIL $*" >&2; exit 1; }
ok() { echo "ok   $*"; }
has_line() { grep -Fxq -- "$2" <<<"$1" || fail "$3: missing line '$2'"; }
has_pair() { # consecutive argv lines "$2" then "$3"
  awk -v a="$2" -v b="$3" 'prev == a && $0 == b { found = 1 } { prev = $0 } END { exit !found }' <<<"$1" \
    || fail "$4: missing '$2 $3'"
}

# --- argv (print mode) ---
out="$(env -i PATH="$PATH" HOME="$HOME" LANG=ko_KR.utf8 TZ=Asia/Seoul LOFT_E2E_PORT=5312 VITE_FEATURE_PERFORM=true \
  SECRET_TOKEN=nope LOFT_DB_PASSWORD=nope LOFT_E2E_HERMETIC_PRINT=1 \
  bash "$script" --cpus 0-3 e2e/notices.spec.ts --repeat-each=3 --trace=retain-on-failure --workers 1 -g "a b")"
[ "$(sed -n 1,2p <<<"$out" | tr '\n' ' ')" = "docker run " ] || fail "argv starts with docker run"
has_pair "$out" --network none "network none"
has_line "$out" --rm "removed on exit"
has_pair "$out" --user "$(id -u):$(id -g)" "caller uid:gid"
has_pair "$out" --cpuset-cpus 0-3 "cpu throttle"
has_line "$out" --shm-size "shm for chromium"
grep -Eq '^mcr\.microsoft\.com/playwright:v1\.64\.1-noble@sha256:[0-9a-f]{64}$' <<<"$out" || fail "image pinned by digest"
! grep -Eq '^(-p|--publish|--publish-all|--net|--network=.*|host)$' <<<"$out" || fail "no published ports or host net"
[ "$(grep -c -- '^--network$' <<<"$out")" = 1 ] || fail "exactly one --network"
tail_args="$(sed -n '/^playwright$/,$p' <<<"$out")"
[ "$tail_args" = "$(printf '%s\n' playwright test e2e/notices.spec.ts --repeat-each=3 --trace=retain-on-failure \
  --workers 1 -g "a b")" ] || fail "playwright args passed through in order: $tail_args"
has_pair "$out" --env LOFT_E2E_PORT=5312 "LOFT_E2E_* env"
has_pair "$out" --env VITE_FEATURE_PERFORM=true "VITE_FEATURE_* env"
has_pair "$out" --env CHOKIDAR_USEPOLLING=true "CHOKIDAR default"
has_pair "$out" --env TZ=Asia/Seoul "host TZ"
has_pair "$out" --env LANG=ko_KR.utf8 "host LANG"
! grep -Eq 'SECRET_TOKEN|LOFT_DB_PASSWORD|LOFT_E2E_HERMETIC_PRINT' <<<"$out" || fail "unrelated env not passed"
root="$(cd "$here/../../.." && pwd -P)"
has_pair "$out" --volume "$root:$root" "repo mounted at its own path"
grep -Eq ":ro$" <<<"$(grep -A1 -- '^--volume$' <<<"$out" | grep -F "$(dirname "$(dirname "$(readlink -f "$(command -v node)")")")")" \
  || fail "host node mounted read-only"
ok "argv: network none, uid, rm, digest, cpuset, args and env passthrough"

out="$(CHOKIDAR_USEPOLLING=false LOFT_E2E_HERMETIC_PRINT=1 bash "$script" -- --list)"
has_pair "$out" --env CHOKIDAR_USEPOLLING=false "CHOKIDAR override"
! grep -Fxq -- --cpuset-cpus <<<"$out" || fail "no cpuset without --cpus"
[ "$(tail -n1 <<<"$out")" = --list ] || fail "args after --"
ok "argv: CHOKIDAR override, no throttle by default, -- separator"

# Absolute output outside the repo: parent created and mounted (Playwright recreates the dir itself).
out="$(LOFT_E2E_HERMETIC_PRINT=1 bash "$script" --output="$tmp/runs/x-out")"
has_pair "$out" --volume "$(cd "$tmp/runs" && pwd -P):$tmp/runs" "output parent mounted"
[ -d "$tmp/runs" ] && [ ! -e "$tmp/runs/x-out" ] || fail "only the parent is created"
out="$(LOFT_E2E_HERMETIC_PRINT=1 bash "$script" -o "$tmp/o2/out")"
has_pair "$out" --volume "$(cd "$tmp/o2" && pwd -P):$tmp/o2" "-o form mounted"
out="$(LOFT_E2E_HERMETIC_PRINT=1 bash "$script" --output=rel-out)"
[ "$(grep -c -- '^--volume$' <<<"$out")" = "$(LOFT_E2E_HERMETIC_PRINT=1 bash "$script" | grep -c -- '^--volume$')" ] \
  || fail "relative output adds no mount"
ok "output dirs"

# --- cleanup with a fake docker ---
mkdir -p "$tmp/bin"
cat >"$tmp/bin/docker" <<'EOF'
#!/usr/bin/env bash
echo "$*" >>"$FAKE_DOCKER_LOG"
case "$1" in
  run) [ "${FAKE_DOCKER_SLEEP:-}" ] && { echo started >>"$FAKE_DOCKER_LOG"; exec sleep "$FAKE_DOCKER_SLEEP"; }
    exit "${FAKE_DOCKER_RC:-0}" ;;
  rm) exit 0 ;;
esac
EOF
chmod +x "$tmp/bin/docker"
export FAKE_DOCKER_LOG="$tmp/docker.log"

: >"$FAKE_DOCKER_LOG"; status=0
PATH="$tmp/bin:$PATH" FAKE_DOCKER_RC=7 bash "$script" e2e/x.spec.ts >/dev/null 2>&1 || status=$?
[ "$status" = 7 ] || fail "exit status propagated (got $status)"
name="$(grep -oE -- '--name loft-e2e-hermetic-[0-9]+' "$FAKE_DOCKER_LOG" | cut -d' ' -f2)"
[ -n "$name" ] || fail "container is named"
grep -Fxq "rm -f $name" "$FAKE_DOCKER_LOG" || fail "container removed after a failed run"
ok "failed run: status propagated, container removed"

: >"$FAKE_DOCKER_LOG"
PATH="$tmp/bin:$PATH" FAKE_DOCKER_SLEEP=5 bash "$script" e2e/x.spec.ts >/dev/null 2>&1 &
pid=$!
for _ in $(seq 1 100); do grep -q started "$FAKE_DOCKER_LOG" && break; sleep 0.05; done
grep -q started "$FAKE_DOCKER_LOG" || fail "fake docker run started"
t0=$SECONDS
kill -TERM "$pid"
status=0; wait "$pid" || status=$?
[ $((SECONDS - t0)) -lt 3 ] || fail "TERM handled without waiting for docker run"
[ "$status" = 143 ] || fail "TERM exits 143 (got $status)"
name="$(grep -oE -- '--name loft-e2e-hermetic-[0-9]+' "$FAKE_DOCKER_LOG" | cut -d' ' -f2)"
grep -Fxq "rm -f $name" "$FAKE_DOCKER_LOG" || fail "container removed on TERM"
ok "TERM: container removed promptly, exit 143"

echo 'e2e-hermetic: all checks passed'
