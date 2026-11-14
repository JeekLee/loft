#!/usr/bin/env bash
# M21 X: e2e-hermetic.sh builds a no-network, caller-uid container run, passes Playwright args and the specs' env
# opt-ins through by name (mounting the absolute paths of path-like names), drops secret-like env loudly, refuses
# real-network opt-ins and too-broad mounts, and always removes its container (normal exit, failure, INT, TERM).
# Uses a fake `docker` on PATH; Docker is not needed.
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
  bash "$script" --cpus 0-3 e2e/notices.spec.ts --repeat-each=3 --trace=retain-on-failure --workers 1 -g "a b" 2>/dev/null)"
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
has_pair "$out" --env LOFT_E2E_PORT "LOFT_E2E_* env by name"
has_pair "$out" --env VITE_FEATURE_PERFORM "VITE_FEATURE_* env by name"
! grep -Eq 'LOFT_E2E_PORT=|VITE_FEATURE_PERFORM=|5312' <<<"$out" || fail "caller values never on the docker argv"
has_pair "$out" --env CHOKIDAR_USEPOLLING=true "CHOKIDAR default"
has_pair "$out" --env TZ=Asia/Seoul "host TZ"
has_pair "$out" --env LANG=ko_KR.utf8 "host LANG"
! grep -Eq 'SECRET_TOKEN|LOFT_DB_PASSWORD|LOFT_E2E_HERMETIC_PRINT' <<<"$out" || fail "unrelated env not passed"
root="$(cd "$here/../../.." && pwd -P)"
has_pair "$out" --volume "$root:$root" "repo mounted at its own path"
node_prefix="$(dirname "$(dirname "$(readlink -f "$(command -v node)")")")"
has_pair "$out" --volume "$node_prefix:$node_prefix:ro" "host node mounted read-only"
ok "argv: network none, uid, rm, digest, cpuset, args and env passthrough"

out="$(CHOKIDAR_USEPOLLING=false LOFT_E2E_HERMETIC_PRINT=1 bash "$script" -- --list 2>/dev/null)"
has_pair "$out" --env CHOKIDAR_USEPOLLING=false "CHOKIDAR override"
! grep -Fxq -- --cpuset-cpus <<<"$out" || fail "no cpuset without --cpus"
[ "$(tail -n1 <<<"$out")" = --list ] || fail "args after --"
ok "argv: CHOKIDAR override, no throttle by default, -- separator"

# Font/fontconfig mounts are read-only and mirror the host paths; the container HOME is per run.
out="$(LOFT_E2E_HERMETIC_PRINT=1 bash "$script" 2>/dev/null)"
fonts=0
for dir in /usr/share/fonts /usr/local/share/fonts /etc/fonts /usr/share/fontconfig /var/cache/fontconfig; do
  [ -d "$dir" ] || continue
  has_pair "$out" --volume "$dir:$dir:ro" "read-only font mount $dir"; fonts=$((fonts + 1))
done
[ "$fonts" -gt 0 ] || fail "host has font dirs to mount"
grep -Eq '^HOME=/tmp/loft-e2e-hermetic-[0-9]+-home$' <<<"$(grep -A1 -- '^--env$' <<<"$out")" || fail "per-run container HOME"
ok "fonts read-only ($fonts dirs), per-run HOME"

# Absolute output outside the repo: parent created and mounted (Playwright recreates the dir itself).
out="$(LOFT_E2E_HERMETIC_PRINT=1 bash "$script" --output="$tmp/runs/x-out" 2>/dev/null)"
has_pair "$out" --volume "$(cd "$tmp/runs" && pwd -P):$tmp/runs" "output parent mounted"
[ -d "$tmp/runs" ] && [ ! -e "$tmp/runs/x-out" ] || fail "only the parent is created"
out="$(LOFT_E2E_HERMETIC_PRINT=1 bash "$script" -o "$tmp/o2/out" 2>/dev/null)"
has_pair "$out" --volume "$(cd "$tmp/o2" && pwd -P):$tmp/o2" "-o form mounted"
out="$(LOFT_E2E_HERMETIC_PRINT=1 bash "$script" --output=rel-out 2>/dev/null)"
[ "$(grep -c -- '^--volume$' <<<"$out")" = "$(LOFT_E2E_HERMETIC_PRINT=1 bash "$script" 2>/dev/null | grep -c -- '^--volume$')" ] \
  || fail "relative output adds no mount"
ok "output dirs"

# Spec opt-ins: LOFT_*, *_EVIDENCE*, A2_*, G1_* are forwarded; absolute paths outside the repo are mounted.
err="$tmp/err"
out="$(env -i PATH="$PATH" HOME="$HOME" LOFT_E2E_HERMETIC_PRINT=1 LOFT_W1_EVIDENCE="$tmp/ev/w1" LOFT_F2_EVIDENCE=rel/f2 \
  A2_EVIDENCE_PATH="$tmp/a2/out.json" G1_PHASE=before LOFT_PERFORM_DIAGNOSTICS=true LOFT_T1_MOCK_DIR="$tmp/mock" \
  LOFT_DB_PASSWORD=pw-value LOFT_GOOGLE_CLIENT_SECRET=gs-value LOFT_VOICE_LIVEKIT_API_KEY=k-value VITE_OTHER=1 \
  bash "$script" 2>"$err")"
for name in LOFT_W1_EVIDENCE LOFT_F2_EVIDENCE A2_EVIDENCE_PATH G1_PHASE LOFT_PERFORM_DIAGNOSTICS LOFT_T1_MOCK_DIR; do
  has_pair "$out" --env "$name" "forward $name by name"
done
! grep -Eq 'rel/f2|=before|LOFT_PERFORM_DIAGNOSTICS=|LOFT_W1_EVIDENCE=' <<<"$(grep -A1 -- '^--env$' <<<"$out")" || fail "forwarded values not on the argv"
grep -q "warning: LOFT_W1_EVIDENCE: creating $tmp/ev/w1 on the host" "$err" || fail "warns before creating a mount dir"
real_tmp="$(cd "$tmp" && pwd -P)"
has_pair "$out" --volume "$real_tmp/ev/w1:$tmp/ev/w1" "evidence dir mounted"
[ -d "$tmp/ev/w1" ] || fail "evidence dir created"
has_pair "$out" --volume "$real_tmp/a2:$tmp/a2" "evidence file's dir mounted"
[ -d "$tmp/a2" ] && [ ! -e "$tmp/a2/out.json" ] || fail "only the file's dir is created"
has_pair "$out" --volume "$real_tmp/mock:$tmp/mock" "mock dir mounted"
! grep -q 'rel/f2' <<<"$(grep -A1 -- '^--volume$' <<<"$out")" || fail "relative value not mounted"
! grep -Eq 'LOFT_DB_PASSWORD|LOFT_GOOGLE_CLIENT_SECRET|LOFT_VOICE_LIVEKIT_API_KEY|VITE_OTHER' <<<"$out" \
  || fail "secret-like and other VITE_* not forwarded"
for var in LOFT_DB_PASSWORD LOFT_GOOGLE_CLIENT_SECRET LOFT_VOICE_LIVEKIT_API_KEY VITE_OTHER; do
  grep -q "warning: $var is set but not forwarded" "$err" || fail "warns about dropped $var"
done
! grep -Eq 'pw-value|gs-value|k-value' "$err" || fail "warnings never print values"
ok "spec opt-ins forwarded and mounted; secret-like dropped with a warning (name only)"

# Wider secret-like names are dropped; an absolute value of a non-path-like name is forwarded, never mounted or created.
out="$(env -i PATH="$PATH" HOME="$HOME" LOFT_E2E_HERMETIC_PRINT=1 LOFT_SMTP_PASS=p1 LOFT_AUTH_HEADER=p2 \
  LOFT_COOKIE_JAR=p3 LOFT_SESSION_ID=p4 LOFT_PROFILE_X="$tmp/not-a-mount" bash "$script" 2>"$err")"
for var in LOFT_SMTP_PASS LOFT_AUTH_HEADER LOFT_COOKIE_JAR LOFT_SESSION_ID; do
  ! grep -Fxq "$var" <<<"$out" || fail "secret-like $var not forwarded"
  grep -q "warning: $var is set but not forwarded (secret-like name)" "$err" || fail "warns about dropped $var"
done
! grep -Eq 'p1|p2|p3|p4' "$err" || fail "warnings never print values"
has_pair "$out" --env LOFT_PROFILE_X "non-path-like name still forwarded"
! grep -q "not-a-mount" <<<"$out" || fail "non-path-like value not mounted"
[ ! -e "$tmp/not-a-mount" ] || fail "non-path-like value creates nothing on the host"
grep -q "warning: LOFT_PROFILE_X has an absolute path value but is not mounted" "$err" || fail "warns about the unmounted path"
ok "wider secret filter (PASS, AUTH, COOKIE, SESSION); only path-like names are mounted"

# Real-network opt-ins are refused with a pointer to the host runner (exit 2, docker never runs); empty values pass.
for var in LOFT_SC_REAL_WIDGET LOFT_MF_REAL_WIDGET LOFT_E2E_SOUNDCLOUD_REAL; do
  status=0; msg="$(env -i PATH="$PATH" HOME="$HOME" LOFT_E2E_HERMETIC_PRINT=1 "$var=1" bash "$script" 2>&1 >/dev/null)" || status=$?
  [ "$status" = 2 ] && grep -q "$var needs the real network" <<<"$msg" && grep -q "pnpm --filter @loft/web e2e" <<<"$msg" \
    || fail "$var refused with the host command (status $status): $msg"
done
env -i PATH="$PATH" HOME="$HOME" LOFT_E2E_HERMETIC_PRINT=1 LOFT_SC_REAL_WIDGET= bash "$script" >/dev/null 2>&1 \
  || fail "an empty real-network opt-in (off) is not refused"
ok "real-network opt-ins refused (SC/MF real widget, real SoundCloud), empty = off accepted"

# Too-broad mounts are refused with a clear message (exit 2, docker never runs).
refuse() { # <name> <pattern> <cmd...>
  local name="$1" pattern="$2" status=0 msg; shift 2
  msg="$("$@" 2>&1 >/dev/null)" || status=$?
  [ "$status" = 2 ] && grep -q -- "$pattern" <<<"$msg" || fail "$name refused (status $status): $msg"
}
refuse "output under /tmp" "too broad" env LOFT_E2E_HERMETIC_PRINT=1 bash "$script" --output=/tmp/pw-out
refuse "output under \$HOME" "nest it one level deeper" env LOFT_E2E_HERMETIC_PRINT=1 bash "$script" --output="$HOME/pw-out"
refuse "output at /" "too broad" env LOFT_E2E_HERMETIC_PRINT=1 bash "$script" -o /pw-out
refuse "evidence = \$HOME" "too broad" env LOFT_E2E_HERMETIC_PRINT=1 LOFT_EVIDENCE_DIR="$HOME" bash "$script"
refuse "evidence = /tmp" "too broad" env LOFT_E2E_HERMETIC_PRINT=1 LOFT_EVIDENCE_DIR=/tmp bash "$script"
mkdir -p "$tmp/fakehome/bin"
printf '#!/usr/bin/env bash\nexec %q "$@"\n' "$(readlink -f "$(command -v node)")" >"$tmp/fakehome/bin/node"
chmod +x "$tmp/fakehome/bin/node"
refuse "node prefix = \$HOME" "too broad to mount" env HOME="$tmp/fakehome" PATH="$tmp/fakehome/bin:$PATH" \
  LOFT_E2E_HERMETIC_PRINT=1 bash "$script"
ok "broad mounts refused (output parent /, /tmp, \$HOME; evidence /tmp, \$HOME; node prefix \$HOME)"

# --- cleanup with a fake docker ---
mkdir -p "$tmp/bin"
cat >"$tmp/bin/docker" <<'EOF'
#!/usr/bin/env bash
echo "$*" >>"$FAKE_DOCKER_LOG"
echo "env LOFT_E2E_PORT=${LOFT_E2E_PORT-unset}" >>"$FAKE_DOCKER_LOG"
case "$1" in
  run) if [ "${FAKE_DOCKER_SLEEP:-}" ]; then
      sleep "$FAKE_DOCKER_SLEEP" & echo $! >"$FAKE_DOCKER_LOG.pid"; echo started >>"$FAKE_DOCKER_LOG"; wait; exit 137
    fi
    exit "${FAKE_DOCKER_RC:-0}" ;;
  rm) [ -f "$FAKE_DOCKER_LOG.pid" ] && kill "$(cat "$FAKE_DOCKER_LOG.pid")" 2>/dev/null; exit 0 ;;
esac
EOF
chmod +x "$tmp/bin/docker"
export FAKE_DOCKER_LOG="$tmp/docker.log"

: >"$FAKE_DOCKER_LOG"; status=0
PATH="$tmp/bin:$PATH" FAKE_DOCKER_RC=7 LOFT_E2E_PORT=5399 bash "$script" e2e/x.spec.ts >/dev/null 2>&1 || status=$?
[ "$status" = 7 ] || fail "exit status propagated (got $status)"
grep -Fxq "env LOFT_E2E_PORT=5399" "$FAKE_DOCKER_LOG" || fail "a variable forwarded by name reaches docker's environment"
! grep -q 'LOFT_E2E_PORT=5399' <<<"$(grep '^run ' "$FAKE_DOCKER_LOG")" || fail "value not on docker run argv"
name="$(grep -oE -- '--name loft-e2e-hermetic-[0-9]+' "$FAKE_DOCKER_LOG" | cut -d' ' -f2)"
[ -n "$name" ] || fail "container is named"
grep -Fxq "rm -f $name" "$FAKE_DOCKER_LOG" || fail "container removed after a failed run"
ok "failed run: status propagated, container removed"

# INT and TERM: the trap removes the container at once (the fake container process ends with it), exit 130/143.
# `set -m` so the backgrounded script does not start with SIGINT ignored (non-interactive bash ignores it for `&`).
for sig in INT TERM; do
  : >"$FAKE_DOCKER_LOG"; rm -f "$FAKE_DOCKER_LOG.pid"
  set -m
  PATH="$tmp/bin:$PATH" FAKE_DOCKER_SLEEP=5 bash "$script" e2e/x.spec.ts >/dev/null 2>&1 &
  pid=$!
  set +m
  for _ in $(seq 1 100); do grep -q started "$FAKE_DOCKER_LOG" && break; sleep 0.05; done
  grep -q started "$FAKE_DOCKER_LOG" || fail "fake docker run started ($sig)"
  sleeper="$(cat "$FAKE_DOCKER_LOG.pid")"
  t0=$SECONDS
  kill -"$sig" "$pid"
  status=0; wait "$pid" || status=$?
  [ $((SECONDS - t0)) -lt 3 ] || fail "$sig handled without waiting for docker run"
  want=143; [ "$sig" = INT ] && want=130
  [ "$status" = "$want" ] || fail "$sig exits $want (got $status)"
  name="$(grep -oE -- '--name loft-e2e-hermetic-[0-9]+' "$FAKE_DOCKER_LOG" | cut -d' ' -f2)"
  grep -Fxq "rm -f $name" "$FAKE_DOCKER_LOG" || fail "container removed on $sig"
  ! kill -0 "$sleeper" 2>/dev/null || fail "fake container process ended on $sig"
  ok "$sig: container removed promptly, exit $want"
done

echo 'e2e-hermetic: all checks passed'
