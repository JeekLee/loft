#!/usr/bin/env bash
# Tests infra/scripts/lib/server-flags.sh against the exact ssh argv it builds (re-review N1).
# A fake `ssh` does what sshd does: it joins the command words with spaces and runs them with `sh -c`. A fake `docker`
# accepts only `docker inspect --format '{{json .Config.Env}}' <id>` as separate words, so a template split by the
# remote shell fails like the real docker ("unclosed action").
#   bash infra/scripts/test/server-flags.test.sh
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/bin"

cat >"$work/bin/ssh" <<'FAKE'
#!/usr/bin/env bash
# Fake ssh: skip options, take the host, run the rest as a remote shell would.
while [ $# -gt 0 ]; do
  case "$1" in
    -o | -L | -p | -i) shift 2 ;;
    -N | -T | -q) shift ;;
    *) break ;;
  esac
done
host="$1"; shift
[ "$host" = fake-vm ] || { echo "fake ssh: unexpected host $host" >&2; exit 255; }
exec sh -c "$*"
FAKE

cat >"$work/bin/docker" <<'FAKE'
#!/usr/bin/env bash
# Fake docker: inspect with the exact template, otherwise fail like the real template parser.
if [ "$#" = 4 ] && [ "$1" = inspect ] && [ "$2" = --format ] && [ "$3" = '{{json .Config.Env}}' ]; then
  [ "$4" = "$FAKE_CONTAINER" ] || { echo "Error: No such object: $4" >&2; exit 1; }
  printf '%s\n' "$FAKE_ENV_JSON"
  exit 0
fi
echo "template parsing error: template: :1: unclosed action (argv: $*)" >&2
exit 64
FAKE
chmod +x "$work/bin/ssh" "$work/bin/docker"
export PATH="$work/bin:$PATH"
export FAKE_CONTAINER=0123abcdef

# shellcheck source=SCRIPTDIR/../lib/server-flags.sh
. "$here/../lib/server-flags.sh"
# shellcheck disable=SC2034 # read by the sourced functions
ssh_opts=(-o BatchMode=yes -o ConnectTimeout=15 -o ServerAliveInterval=15)

failures=0
check() { # check NAME EXPECTED_STATUS EXPECTED_OUTPUT_REGEX -- command...
  local name="$1" want="$2" pattern="$3" out status
  shift 4
  set +e
  out="$("$@" 2>&1)"
  status=$?
  set -e
  if [ "$status" = "$want" ] && grep -Eq -- "$pattern" <<<"$out"; then echo "ok   $name"
  else echo "FAIL $name (status $status, want $want): $out" >&2; failures=$((failures + 1)); fi
}

# The fake is strict: the pre-fix argv (template as separate ssh words) fails exactly like production would.
check "the fake reproduces N1 for the old argv" 64 "unclosed action" -- \
  ssh "${ssh_opts[@]}" fake-vm docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' "$FAKE_CONTAINER"

export FAKE_ENV_JSON='["LOFT_FEATURES_NOTIFICATIONS=true","LOFT_FEATURES_STUDIO_NOTICES=true","LOFT_FEATURES_STUDIO_DESIGNS=true","LOFT_FEATURES_STUDIO_PLAYLIST=true","LOFT_FEATURES_FRIENDS=true","LOFT_FEATURES_BAG_LIBRARY=true","LOFT_FEATURES_PERFORM=true","PATH=/usr/bin","LOFT_FEATURES_STUDIOS=true","LOFT_FEATURES_VOICE=true","LOFT_FEATURES_PLAYBACK=true","LOFT_STORAGE_KIND=oci","LOFT_DB_PASSWORD=x y"]'
check "reads the env through ssh as KEY=VALUE lines" 0 "^LOFT_FEATURES_STUDIOS=true$" -- read_server_env fake-vm "$FAKE_CONTAINER"
check "values with spaces survive" 0 "^LOFT_DB_PASSWORD=x y$" -- read_server_env fake-vm "$FAKE_CONTAINER"
check "all on: prints shipped flags, status 0" 0 "server LOFT_FEATURES_VOICE=true" -- server_flags_report fake-vm "$FAKE_CONTAINER"
check "prints the perform flag (M6)" 0 "server LOFT_FEATURES_PERFORM=true" -- server_flags_report fake-vm "$FAKE_CONTAINER"
check "prints the playback flag (M5)" 0 "server LOFT_FEATURES_PLAYBACK=true" -- server_flags_report fake-vm "$FAKE_CONTAINER"
check "prints the storage kind (M5)" 0 "server LOFT_STORAGE_KIND=oci" -- server_flags_report fake-vm "$FAKE_CONTAINER"

export FAKE_ENV_JSON='["LOFT_FEATURES_NOTIFICATIONS=true","LOFT_FEATURES_STUDIO_NOTICES=true","LOFT_FEATURES_STUDIO_DESIGNS=true","LOFT_FEATURES_STUDIO_PLAYLIST=true","LOFT_FEATURES_FRIENDS=true","LOFT_FEATURES_BAG_LIBRARY=true","LOFT_FEATURES_PERFORM=true","LOFT_FEATURES_VOICE=TRUE"]'
check "studios unset = the application.yml default (on)" 0 "server LOFT_FEATURES_STUDIOS=unset" -- server_flags_report fake-vm "$FAKE_CONTAINER"

export FAKE_ENV_JSON='["LOFT_FEATURES_NOTIFICATIONS=true","LOFT_FEATURES_STUDIO_NOTICES=true","LOFT_FEATURES_STUDIO_DESIGNS=true","LOFT_FEATURES_STUDIO_PLAYLIST=true","LOFT_FEATURES_FRIENDS=true","LOFT_FEATURES_BAG_LIBRARY=true","LOFT_FEATURES_PERFORM=true","LOFT_FEATURES_STUDIOS=False","LOFT_FEATURES_VOICE=true"]'
check "studios false: status 2 (the deploy fails)" 2 "studios off" -- server_flags_report fake-vm "$FAKE_CONTAINER"

export FAKE_ENV_JSON='["LOFT_FEATURES_NOTIFICATIONS=true","LOFT_FEATURES_STUDIO_NOTICES=true","LOFT_FEATURES_STUDIO_DESIGNS=true","LOFT_FEATURES_STUDIO_PLAYLIST=true","LOFT_FEATURES_FRIENDS=true","LOFT_FEATURES_BAG_LIBRARY=true","LOFT_FEATURES_PERFORM=true","LOFT_FEATURES_STUDIOS=yes","LOFT_FEATURES_VOICE=true"]'
check "studios invalid: status 2" 2 "studios off" -- server_flags_report fake-vm "$FAKE_CONTAINER"

# Voice: application.yml defaults to false, so on the server an unset value is OFF (compose always passes it).
export FAKE_ENV_JSON='["LOFT_FEATURES_NOTIFICATIONS=true","LOFT_FEATURES_STUDIO_NOTICES=true","LOFT_FEATURES_STUDIO_DESIGNS=true","LOFT_FEATURES_STUDIO_PLAYLIST=true","LOFT_FEATURES_FRIENDS=true","LOFT_FEATURES_BAG_LIBRARY=true","LOFT_FEATURES_PERFORM=true","LOFT_FEATURES_STUDIOS=true","LOFT_FEATURES_VOICE=false"]'
check "voice false: status 2 (the deploy fails)" 2 "voice off" -- server_flags_report fake-vm "$FAKE_CONTAINER"

export FAKE_ENV_JSON='["LOFT_FEATURES_NOTIFICATIONS=true","LOFT_FEATURES_STUDIO_NOTICES=true","LOFT_FEATURES_STUDIO_DESIGNS=true","LOFT_FEATURES_STUDIO_PLAYLIST=true","LOFT_FEATURES_FRIENDS=true","LOFT_FEATURES_BAG_LIBRARY=true","LOFT_FEATURES_PERFORM=true","LOFT_FEATURES_STUDIOS=true"]'
check "voice unset on the server = the application.yml default (off): status 2" 2 "voice off" -- server_flags_report fake-vm "$FAKE_CONTAINER"

for value in false yes; do
  export FAKE_ENV_JSON="[\"LOFT_FEATURES_NOTIFICATIONS=true\",\"LOFT_FEATURES_STUDIO_NOTICES=true\",\"LOFT_FEATURES_STUDIO_DESIGNS=true\",\"LOFT_FEATURES_STUDIO_PLAYLIST=true\",\"LOFT_FEATURES_FRIENDS=true\",\"LOFT_FEATURES_BAG_LIBRARY=true\",\"LOFT_FEATURES_PERFORM=true\",\"LOFT_FEATURES_STUDIOS=true\",\"LOFT_FEATURES_VOICE=true\",\"LOFT_FEATURES_PLAYBACK=$value\"]"
  check "playback $value refuses deploy" 2 "playback off" -- server_flags_report fake-vm "$FAKE_CONTAINER"
done
export FAKE_ENV_JSON='["LOFT_FEATURES_NOTIFICATIONS=true","LOFT_FEATURES_STUDIO_NOTICES=true","LOFT_FEATURES_STUDIO_DESIGNS=true","LOFT_FEATURES_STUDIO_PLAYLIST=true","LOFT_FEATURES_FRIENDS=true","LOFT_FEATURES_BAG_LIBRARY=true","LOFT_FEATURES_PERFORM=true","LOFT_FEATURES_VOICE=true","LOFT_FEATURES_PLAYBACK=TRUE"]'
check "playback TRUE is on" 0 "server LOFT_FEATURES_PLAYBACK=TRUE" -- server_flags_report fake-vm "$FAKE_CONTAINER"
export FAKE_ENV_JSON='["LOFT_FEATURES_NOTIFICATIONS=true","LOFT_FEATURES_STUDIO_NOTICES=true","LOFT_FEATURES_STUDIO_DESIGNS=true","LOFT_FEATURES_STUDIO_PLAYLIST=true","LOFT_FEATURES_FRIENDS=true","LOFT_FEATURES_BAG_LIBRARY=true","LOFT_FEATURES_PERFORM=true","LOFT_FEATURES_VOICE=true"]'
check "playback unset uses the shipped application default" 0 "server LOFT_FEATURES_PLAYBACK=unset" -- server_flags_report fake-vm "$FAKE_CONTAINER"

check "an unreadable env is only a warning (status 1)" 1 "WARNING: could not read" -- server_flags_report fake-vm ffff0000
check "no container id is only a warning (status 1)" 1 "WARNING: could not read" -- server_flags_report fake-vm ""

for value in false yes ""; do
  export FAKE_ENV_JSON="[\"LOFT_FEATURES_NOTIFICATIONS=true\",\"LOFT_FEATURES_STUDIO_NOTICES=true\",\"LOFT_FEATURES_STUDIO_DESIGNS=true\",\"LOFT_FEATURES_STUDIO_PLAYLIST=true\",\"LOFT_FEATURES_FRIENDS=true\",\"LOFT_FEATURES_BAG_LIBRARY=true\",\"LOFT_FEATURES_VOICE=true\",\"LOFT_FEATURES_PERFORM=$value\"]"
  check "perform ${value:-unset} refuses deploy" 2 "perform off" -- server_flags_report fake-vm "$FAKE_CONTAINER"
done
export FAKE_ENV_JSON='["LOFT_FEATURES_NOTIFICATIONS=true","LOFT_FEATURES_STUDIO_NOTICES=true","LOFT_FEATURES_STUDIO_DESIGNS=true","LOFT_FEATURES_STUDIO_PLAYLIST=true","LOFT_FEATURES_FRIENDS=true","LOFT_FEATURES_BAG_LIBRARY=true","LOFT_FEATURES_VOICE=true","LOFT_FEATURES_PERFORM=TRUE"]'
check "perform TRUE is on" 0 "server LOFT_FEATURES_PERFORM=TRUE" -- server_flags_report fake-vm "$FAKE_CONTAINER"

# M16 requires explicit runtime proof; only pre-M16 absent entries are compatible on rollback.
for mode in deploy rollback; do
  for value in false yes ""; do
    export FAKE_ENV_JSON="[\"LOFT_FEATURES_NOTIFICATIONS=true\",\"LOFT_FEATURES_STUDIO_NOTICES=true\",\"LOFT_FEATURES_STUDIO_DESIGNS=true\",\"LOFT_FEATURES_STUDIO_PLAYLIST=true\",\"LOFT_FEATURES_VOICE=true\",\"LOFT_FEATURES_PERFORM=true\",\"LOFT_FEATURES_BAG_LIBRARY=true\",\"LOFT_FEATURES_FRIENDS=$value\"]"
    check "$mode refuses friends ${value:-empty}" 2 "friends off" -- server_flags_report fake-vm "$FAKE_CONTAINER" "$mode"
  done
  export FAKE_ENV_JSON='["LOFT_FEATURES_NOTIFICATIONS=true","LOFT_FEATURES_STUDIO_NOTICES=true","LOFT_FEATURES_STUDIO_DESIGNS=true","LOFT_FEATURES_STUDIO_PLAYLIST=true","LOFT_FEATURES_VOICE=true","LOFT_FEATURES_PERFORM=true","LOFT_FEATURES_BAG_LIBRARY=true","LOFT_FEATURES_FRIENDS=TRUE"]'
  check "$mode accepts friends TRUE" 0 "server LOFT_FEATURES_FRIENDS=TRUE" -- server_flags_report fake-vm "$FAKE_CONTAINER" "$mode"
done
export FAKE_ENV_JSON='["LOFT_FEATURES_NOTIFICATIONS=true","LOFT_FEATURES_STUDIO_NOTICES=true","LOFT_FEATURES_STUDIO_DESIGNS=true","LOFT_FEATURES_STUDIO_PLAYLIST=true","LOFT_FEATURES_VOICE=true","LOFT_FEATURES_PERFORM=true","LOFT_FEATURES_BAG_LIBRARY=true"]'
check "deploy requires explicit friends env" 2 "friends off" -- server_flags_report fake-vm "$FAKE_CONTAINER"
check "pre-M16 rollback accepts absent friends env" 0 "rollback.*FRIENDS absent" -- server_flags_report fake-vm "$FAKE_CONTAINER" rollback

check "flag_state quoted TRUE" 0 "^on$" -- flag_state '"TRUE"'
check "flag_state 'false'" 0 "^off$" -- flag_state "'false'"
check "flag_state empty = unset" 0 "^unset$" -- flag_state ""
check "flag_state yes" 0 "^invalid$" -- flag_state yes
# The env file (.env.prod) side: unset means the compose default, which is true for all shipped flags.
check "env_flag_state unset" 0 "^on$" -- env_flag_state ""
check "env_flag_state false" 0 "^off$" -- env_flag_state FALSE

# Execute deploy.sh's own preflight loop with synthetic values; fail before any shipping.
preflight="$(sed -n '/^for key in LOFT_FEATURES_STUDIOS /,/^done$/p' "$here/../deploy.sh")"
[ -n "$preflight" ] || { echo "missing deploy flag preflight" >&2; exit 1; }
env_value() { [ "$1" != LOFT_FEATURES_PERFORM ] || printf '%s' "$PREFLIGHT_PERFORM"; }
die() { echo "$*" >&2; exit 2; }
env_file=/dev/null
for PREFLIGHT_PERFORM in false yes; do
  check "deploy preflight refuses perform $PREFLIGHT_PERFORM" 2 "LOFT_FEATURES_PERFORM" -- eval "$preflight"
done
PREFLIGHT_PERFORM=""
check "deploy preflight accepts compose default perform on" 0 "^$" -- eval "$preflight"

# Vite can move inlined env into a preloaded shared chunk (the M6 production image does).
fetch_bundle="$(sed -n '/^  # Fetch entry and modulepreloaded/,/^  # End emitted bundle fetch/p' "$here/../smoke.sh")"
[ -n "$fetch_bundle" ] || { echo "FAIL public bundle must fetch shared chunks" >&2; exit 1; }
curl() {
  case "${*: -1}" in
    http://bundle/) printf '<script src="/assets/index.js"></script><link rel="modulepreload" href="/assets/shared.js">' ;;
    http://bundle/assets/index.js) printf 'entry without env' ;;
    http://bundle/assets/shared.js) printf 'VITE_FEATURE_NOTIFICATIONS:"true",VITE_FEATURE_STUDIO_NOTICES:"true",VITE_FEATURE_STUDIO_DESIGNS:"true",VITE_FEATURE_STUDIO_PLAYLIST:"true",VITE_FEATURE_FRIENDS:"true",VITE_FEATURE_BAG_LIBRARY:"true",VITE_FEATURE_PLAYBACK:"true",VITE_FEATURE_PERFORM:"true"' ;;
    *) return 99 ;;
  esac
}
base=http://bundle
eval "$fetch_bundle"
[[ "$entry" = *'VITE_FEATURE_FRIENDS:"true"'* ]] || { echo "FAIL shared env missing" >&2; exit 1; }
unset -f curl

# Run the public bundle checks from smoke.sh against synthetic emitted entries.
bundle_checks="$(sed -n '/^  for flag in PLAYBACK PERFORM BAG_LIBRARY FRIENDS STUDIO_PLAYLIST STUDIO_DESIGNS STUDIO_NOTICES NOTIFICATIONS; do$/,/^  done$/p' "$here/../smoke.sh")"
[ -n "$bundle_checks" ] || { echo "missing public bundle checks" >&2; exit 1; }
pass() { echo "$*"; }
fail() { echo "$*" >&2; exit 2; }
mode=deploy
asset=/assets/index-test.js
entry='VITE_FEATURE_NOTIFICATIONS:"true",VITE_FEATURE_STUDIO_NOTICES:"true",VITE_FEATURE_STUDIO_DESIGNS:"true",VITE_FEATURE_STUDIO_PLAYLIST:"true",VITE_FEATURE_FRIENDS:"true",VITE_FEATURE_BAG_LIBRARY:"true",VITE_FEATURE_PLAYBACK:"true",VITE_FEATURE_PERFORM:"true"'
check "public bundle has perform on" 0 "VITE_FEATURE_PERFORM=true" -- eval "$bundle_checks"
entry='VITE_FEATURE_NOTIFICATIONS:"true",VITE_FEATURE_STUDIO_NOTICES:"true",VITE_FEATURE_STUDIO_DESIGNS:"true",VITE_FEATURE_STUDIO_PLAYLIST:"true",VITE_FEATURE_FRIENDS:"true",VITE_FEATURE_BAG_LIBRARY:"true",VITE_FEATURE_PLAYBACK:"true",VITE_FEATURE_PERFORM:"false"'
check "public bundle rejects perform off" 2 "PERFORM off" -- eval "$bundle_checks"
entry='VITE_FEATURE_NOTIFICATIONS:"true",VITE_FEATURE_STUDIO_NOTICES:"true",VITE_FEATURE_STUDIO_DESIGNS:"true",VITE_FEATURE_STUDIO_PLAYLIST:"true",VITE_FEATURE_FRIENDS:"true",VITE_FEATURE_BAG_LIBRARY:"true",VITE_FEATURE_PLAYBACK:"true"'
check "public bundle rejects absent perform" 2 "PERFORM off" -- eval "$bundle_checks"

if [ "$failures" -gt 0 ]; then
  echo "server-flags: $failures check(s) failed" >&2
  exit 1
fi
echo "server-flags: all checks passed"
