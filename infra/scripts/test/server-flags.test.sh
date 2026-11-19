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

# Launched features must not regain infrastructure switches: only configuration/capability gates remain.
repo_root="$here/../../.."
# M23 web build flags remain off before LAUNCH; web feature-flags.test.ts checks their false defaults.
expected=$'MESSAGES\nPERFORM\nSTUDIO_EVENTS\nSTUDIO_NEON\nVOICE'
actual="$(sed -n 's/^ARG VITE_FEATURE_\([A-Z_]*\)=.*/\1/p' "$repo_root/apps/web/Dockerfile" | sort)"
[ "$actual" = "$expected" ] || { echo "FAIL unexpected Docker feature args: $actual" >&2; exit 1; }
expected=$'MESSAGES\nPERFORM\nSTUDIO_EVENTS\nSTUDIO_NEON\nVOICE'
actual="$(sed -n 's/^      LOFT_FEATURES_\([A-Z_]*\):.*/\1/p' "$repo_root/infra/compose.prod.yml" | sort)"
[ "$actual" = "$expected" ] || { echo "FAIL unexpected compose feature env: $actual" >&2; exit 1; }

# The fake is strict: the pre-fix argv (template as separate ssh words) fails exactly like production would.
check "the fake reproduces N1 for the old argv" 64 "unclosed action" -- \
  ssh "${ssh_opts[@]}" fake-vm docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' "$FAKE_CONTAINER"

export FAKE_ENV_JSON='["LOFT_FEATURES_STUDIO_EVENTS=false","LOFT_FEATURES_STUDIO_NEON=false","LOFT_FEATURES_PERFORM=true","LOFT_FEATURES_VOICE=true","LOFT_FEATURES_MESSAGES=true","LOFT_STORAGE_KIND=oci","LOFT_DB_PASSWORD=x y"]'
check "reads the env through ssh as KEY=VALUE lines" 0 "^LOFT_FEATURES_VOICE=true$" -- read_server_env fake-vm "$FAKE_CONTAINER"
check "values with spaces survive" 0 "^LOFT_DB_PASSWORD=x y$" -- read_server_env fake-vm "$FAKE_CONTAINER"
check "all on: prints shipped flags" 0 "server LOFT_FEATURES_VOICE=true" -- server_flags_report fake-vm "$FAKE_CONTAINER"
check "prints perform" 0 "server LOFT_FEATURES_PERFORM=true" -- server_flags_report fake-vm "$FAKE_CONTAINER"
check "prints messages" 0 "server LOFT_FEATURES_MESSAGES=true" -- server_flags_report fake-vm "$FAKE_CONTAINER"
check "prints storage kind" 0 "server LOFT_STORAGE_KIND=oci" -- server_flags_report fake-vm "$FAKE_CONTAINER"

check "missing container warns" 1 "WARNING" -- server_flags_report fake-vm ""
check "unknown container warns" 1 "WARNING" -- server_flags_report fake-vm ffff0000

# Retain strict ssh/template coverage above, but avoid a Python/ssh process per flag permutation.
read_server_env() { printf '%s\n' "$server_env"; }
all_on=$'LOFT_FEATURES_VOICE=true\nLOFT_FEATURES_PERFORM=true\nLOFT_FEATURES_MESSAGES=true'
for mode in deploy rollback; do
  for flag in VOICE PERFORM MESSAGES; do
    for value in false yes ''; do
      server_env="$all_on"$'\nLOFT_FEATURES_'"$flag=$value"
      check "$mode rejects $flag=${value:-empty}" 2 "${flag,,} off" -- server_flags_report fake-vm 0123 "$mode"
    done
    server_env="$all_on"$'\nLOFT_FEATURES_'"$flag=TRUE"
    check "$mode accepts $flag TRUE" 0 "server LOFT_FEATURES_$flag=TRUE" -- server_flags_report fake-vm 0123 "$mode"
  done
  server_env=$'LOFT_FEATURES_PERFORM=true\nLOFT_FEATURES_MESSAGES=true'
  check "$mode refuses absent voice" 2 "voice off" -- server_flags_report fake-vm 0123 "$mode"
done
server_env=$'LOFT_FEATURES_VOICE=true\nLOFT_FEATURES_MESSAGES=true'
check "deploy requires perform" 2 "perform off" -- server_flags_report fake-vm 0123
check "pre-M6 rollback permits absent perform" 0 "rollback.*PERFORM absent" -- server_flags_report fake-vm 0123 rollback
server_env=$'LOFT_FEATURES_VOICE=true\nLOFT_FEATURES_PERFORM=true'
check "deploy requires messages (M22 LAUNCH)" 2 "messages off" -- server_flags_report fake-vm 0123
check "pre-M22 rollback permits absent messages" 0 "rollback.*MESSAGES absent in pre-M22" -- server_flags_report fake-vm 0123 rollback
server_env='LOFT_FEATURES_VOICE=true'
check "pre-M6 rollback permits both absent" 0 "rollback.*MESSAGES absent" -- server_flags_report fake-vm 0123 rollback
read_server_env() { return 1; }
check "unreadable env warns" 1 "WARNING" -- server_flags_report fake-vm 0123

check "flag_state quoted TRUE" 0 "^on$" -- flag_state '"TRUE"'
check "flag_state 'false'" 0 "^off$" -- flag_state "'false'"
check "flag_state empty = unset" 0 "^unset$" -- flag_state ""
check "flag_state yes" 0 "^invalid$" -- flag_state yes
# The env file (.env.prod) side: unset means the compose default, which is true for all shipped flags.
check "env_flag_state unset" 0 "^on$" -- env_flag_state ""
check "env_flag_state false" 0 "^off$" -- env_flag_state FALSE

# Execute deploy.sh's own preflight loop with synthetic values; fail before any shipping.
preflight="$(sed -n '/^for key in LOFT_FEATURES_VOICE /,/^done$/p' "$here/../deploy.sh")"
[ -n "$preflight" ] || { echo "missing deploy flag preflight" >&2; exit 1; }
env_value() { [ "$1" != "LOFT_FEATURES_$PREFLIGHT_FLAG" ] || printf '%s' "$PREFLIGHT_VALUE"; }
die() { echo "$*" >&2; exit 2; }
env_file=/dev/null
for PREFLIGHT_FLAG in PERFORM MESSAGES; do
  for PREFLIGHT_VALUE in false yes; do
    check "deploy preflight refuses ${PREFLIGHT_FLAG,,} $PREFLIGHT_VALUE" 2 "LOFT_FEATURES_$PREFLIGHT_FLAG" -- eval "$preflight"
  done
  PREFLIGHT_VALUE=""
  check "deploy preflight accepts compose default ${PREFLIGHT_FLAG,,} on" 0 "^$" -- eval "$preflight"
  PREFLIGHT_VALUE="true"
  check "deploy preflight accepts ${PREFLIGHT_FLAG,,} true" 0 "^$" -- eval "$preflight"
done

# Vite can move inlined env into a preloaded shared chunk (the M6 production image does).
fetch_bundle="$(sed -n '/^  # Fetch entry and modulepreloaded/,/^  # End emitted bundle fetch/p' "$here/../smoke.sh")"
[ -n "$fetch_bundle" ] || { echo "FAIL public bundle must fetch shared chunks" >&2; exit 1; }
curl() {
  case "${*: -1}" in
    http://bundle/) printf '<script src="/assets/index.js"></script><link rel="modulepreload" href="/assets/shared.js">' ;;
    http://bundle/assets/index.js) printf 'entry without env' ;;
    http://bundle/assets/shared.js) printf 'VITE_FEATURE_PERFORM:"true"' ;;
    *) return 99 ;;
  esac
}
base=http://bundle
eval "$fetch_bundle"
[[ "$entry" = *'VITE_FEATURE_PERFORM:"true"'* ]] || { echo "FAIL shared env missing" >&2; exit 1; }
unset -f curl

# Run the public bundle checks from smoke.sh against synthetic emitted entries.
bundle_checks="$(sed -n '/^  for flag in PERFORM MESSAGES; do$/,/^  done$/p' "$here/../smoke.sh")"
[ -n "$bundle_checks" ] || { echo "missing public bundle checks" >&2; exit 1; }
pass() { echo "$*"; }
fail() { echo "$*" >&2; exit 2; }
mode=deploy
asset=/assets/index-test.js
entry='VITE_FEATURE_PERFORM:"true",VITE_FEATURE_MESSAGES:"true"'
check "public bundle has perform on" 0 "VITE_FEATURE_PERFORM=true" -- eval "$bundle_checks"
check "public bundle has messages on" 0 "VITE_FEATURE_MESSAGES=true" -- eval "$bundle_checks"
entry='VITE_FEATURE_PERFORM:"false",VITE_FEATURE_MESSAGES:"true"'
check "public bundle rejects perform off" 2 "PERFORM off" -- eval "$bundle_checks"
entry='VITE_FEATURE_PERFORM:"true",VITE_FEATURE_MESSAGES:"false"'
check "public bundle rejects messages off" 2 "MESSAGES off" -- eval "$bundle_checks"
entry='VITE_FEATURE_PERFORM:"true"'
check "public bundle rejects absent messages" 2 "MESSAGES off" -- eval "$bundle_checks"
entry=''
check "public bundle rejects absent perform" 2 "PERFORM off" -- eval "$bundle_checks"

# --status reports the running server's flags: run deploy.sh's remote snippet (heredoc escapes undone) against a fake
# compose/docker.
status_flags="$(sed -n '/^# The running server.s shipped flags/,/^echo "server flags:/p' "$here/../deploy.sh" | sed 's/\\\$/$/g')"
[ -n "$status_flags" ] || { echo "FAIL deploy.sh --status must report the server flags" >&2; exit 1; }
compose=fake_compose
fake_compose() { echo "$FAKE_CONTAINER"; }
docker() { [ "$1 $2 $3" = "inspect --format {{json .Config.Env}}" ] && printf '%s\n' "$FAKE_ENV_JSON"; }
check "status prints the messages flag" 0 "^server flags: .*LOFT_FEATURES_MESSAGES=true" -- eval "$status_flags"
check "status prints all shipped flags, no other env" 0 "^server flags: LOFT_FEATURES_MESSAGES=true LOFT_FEATURES_PERFORM=true LOFT_FEATURES_STUDIO_EVENTS=false LOFT_FEATURES_STUDIO_NEON=false LOFT_FEATURES_VOICE=true$" -- eval "$status_flags"
fake_compose() { :; }
check "status without a server says unknown" 0 "^server flags: unknown$" -- eval "$status_flags"
unset -f docker fake_compose

# M23 switches are plumbed but remains dark until LAUNCH; it must not join shipped flag enforcement yet.
read_server_env() { printf '%s\n' "$server_env"; }
server_env=$'LOFT_FEATURES_VOICE=true\nLOFT_FEATURES_PERFORM=true\nLOFT_FEATURES_MESSAGES=true\nLOFT_FEATURES_STUDIO_NEON=false'
check "neon remains dark before launch" 0 "LOFT_FEATURES_STUDIO_NEON=false" -- server_flags_report fake-vm "$FAKE_CONTAINER"
grep -qx '      LOFT_FEATURES_STUDIO_NEON: ${LOFT_FEATURES_STUDIO_NEON:-false}' "$here/../../../infra/compose.prod.yml"

server_env="$server_env"$'\nLOFT_FEATURES_STUDIO_EVENTS=false'
check "events remain off before launch" 0 "LOFT_FEATURES_STUDIO_EVENTS=false" -- server_flags_report fake-vm "$FAKE_CONTAINER"
for flag in STUDIO_EVENTS STUDIO_NEON; do
  grep -Fxq "      LOFT_FEATURES_$flag: \${LOFT_FEATURES_$flag:-false}" "$repo_root/infra/compose.prod.yml"
done
server_env="$all_on"$'\nLOFT_FEATURES_STUDIO_EVENTS=true'
check "explicit events true is reported" 0 "LOFT_FEATURES_STUDIO_EVENTS=true" -- server_flags_report fake-vm "$FAKE_CONTAINER"
rm "$work/bin/docker"
hash -r
compose_flags() {
  env -u LOFT_FEATURES_STUDIO_EVENTS -u LOFT_FEATURES_STUDIO_NEON \
    LOFT_DB_USER=test LOFT_DB_PASSWORD=test LOFT_WS_ALLOWED_ORIGINS=https://test.invalid \
    LOFT_GOOGLE_CLIENT_ID=test LOFT_GOOGLE_CLIENT_SECRET=test "$@" \
    docker compose -f "$repo_root/infra/compose.prod.yml" config --format json
}
compose_flags env > "$work/default-compose.json"
python3 -c 'import json,sys; flags=json.load(open(sys.argv[1]))["services"]["server"]["environment"]; assert all(flags["LOFT_FEATURES_"+name] == "false" for name in ("STUDIO_EVENTS", "STUDIO_NEON"))' "$work/default-compose.json"
compose_flags env LOFT_FEATURES_STUDIO_EVENTS=true > "$work/compose.json"
python3 -c 'import json,sys; assert json.load(open(sys.argv[1]))["services"]["server"]["environment"]["LOFT_FEATURES_STUDIO_EVENTS"] == "true"' "$work/compose.json"

if [ "$failures" -gt 0 ]; then
  echo "server-flags: $failures check(s) failed" >&2
  exit 1
fi
echo "server-flags: all checks passed"
