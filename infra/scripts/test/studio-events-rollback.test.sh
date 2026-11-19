#!/usr/bin/env bash
# M23 launch: absent events/neon are compatible with pre-M23 rollback targets.
# Present events must remain on; neon may be disabled independently.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
. "$here/../lib/server-flags.sh"
bundle_checks="$(sed -n '/^  for flag in PERFORM MESSAGES STUDIO_EVENTS; do$/,/^  done$/p' "$here/../smoke.sh")"
neon_checks="$(sed -n '/^  # Neon may be true or false/,/^  else fail .*STUDIO_NEON.*; fi$/p' "$here/../smoke.sh")"
[ -n "$bundle_checks" ] && [ -n "$neon_checks" ]
pass() { echo "$*"; }
fail() { echo "$*" >&2; exit 2; }
read_server_env() { printf '%s\n' "$server_env"; }
check() {
  local name="$1" want="$2" pattern="$3" out status=0
  shift 3
  out="$("$@" 2>&1)" || status=$?
  if [ "$status" != "$want" ] || ! grep -Eq "$pattern" <<<"$out"; then
    echo "FAIL $name (status $status, want $want): $out" >&2; exit 1
  fi
  echo "ok   $name"
}
asset=/assets/pre-M23.js
old_bundle='VITE_FEATURE_PERFORM:"true",VITE_FEATURE_MESSAGES:"true"'
old_env=$'LOFT_FEATURES_VOICE=true\nLOFT_FEATURES_PERFORM=true\nLOFT_FEATURES_MESSAGES=true'
entry="$old_bundle"
server_env="$old_env"
mode=rollback
check "pre-M23 bundle rollback permits absent events" 0 "STUDIO_EVENTS absent in pre-M23" eval "$bundle_checks"
check "pre-M23 bundle rollback permits absent neon" 0 "STUDIO_NEON absent in pre-M23" eval "$neon_checks"
check "pre-M23 server rollback permits absent events and neon" 0 "STUDIO_EVENTS absent in pre-M23" server_flags_report fake-vm 0123 "$mode"
mode=deploy
check "deploy requires events bundle flag" 2 "STUDIO_EVENTS off" eval "$bundle_checks"
check "deploy requires neon bundle configuration" 2 "valid VITE_FEATURE_STUDIO_NEON" eval "$neon_checks"
check "deploy requires server events" 2 "studio_events off" server_flags_report fake-vm 0123 "$mode"
for mode in deploy rollback; do
  for value in false yes '""'; do
    entry="$old_bundle,VITE_FEATURE_STUDIO_EVENTS:$value"
    check "$mode rejects explicit bundle events=$value" 2 "STUDIO_EVENTS off" eval "$bundle_checks"
  done
  for value in false yes ''; do
    server_env="$old_env"$'\nLOFT_FEATURES_STUDIO_EVENTS='"$value"
    check "$mode rejects explicit server events=${value:-empty}" 2 "studio_events off" server_flags_report fake-vm 0123 "$mode"
  done
  for value in true false; do
    entry="$old_bundle,VITE_FEATURE_STUDIO_EVENTS:\"true\",VITE_FEATURE_STUDIO_NEON:\"$value\""
    server_env="$old_env"$'\nLOFT_FEATURES_STUDIO_EVENTS=true\nLOFT_FEATURES_STUDIO_NEON='"$value"
    check "$mode accepts events on with bundle neon=$value" 0 "STUDIO_EVENTS=true" eval "$bundle_checks"
    check "$mode accepts bundle neon=$value" 0 "independently configured" eval "$neon_checks"
    check "$mode accepts and reports server neon=$value" 0 "LOFT_FEATURES_STUDIO_NEON=$value" server_flags_report fake-vm 0123 "$mode"
  done
  entry="$old_bundle,VITE_FEATURE_STUDIO_EVENTS:\"true\",VITE_FEATURE_STUDIO_NEON:\"yes\""
  check "$mode rejects invalid neon bundle" 2 "valid VITE_FEATURE_STUDIO_NEON" eval "$neon_checks"
done
# Exercise the anonymous route smoke from the real script, including rollback's compatibility path.
route_checks="$(sed -n '/^# M23 events route:/,/^fi$/p' "$here/../smoke.sh")"
[ -n "$route_checks" ]
base=http://fake
curl() {
  [ "${*: -1}" = "$base/api/gatherings" ] || return 99
  printf '%s\n%s' "$route_body" "$route_status"
}
mode=deploy
route_body='{"code":"COM-401"}'
route_status=401
check "events route accepts anonymous 401 COM-401" 0 "gatherings anonymous -> 401 COM-401" eval "$route_checks"
for route_status in 404 500 200; do
  check "events route rejects HTTP $route_status" 2 "want 401 COM-401" eval "$route_checks"
done
route_status=401
route_body='login page'
check "events route rejects non-JSON security response" 2 "want 401 COM-401" eval "$route_checks"
mode=rollback
curl() { return 99; }
check "pre-M23 rollback does not probe the new route" 0 "^$" eval "$route_checks"
unset -f curl
repo_root="$here/../../.."
for flag in STUDIO_EVENTS STUDIO_NEON; do
  grep -qx "ARG VITE_FEATURE_$flag=true" "$repo_root/apps/web/Dockerfile"
  grep -Fxq "ENV VITE_FEATURE_$flag=\${VITE_FEATURE_$flag}" "$repo_root/apps/web/Dockerfile"
  grep -Fxq "      LOFT_FEATURES_$flag: \${LOFT_FEATURES_$flag:-true}" "$repo_root/infra/compose.prod.yml"
done
echo 'studio-events-rollback: all checks passed'
