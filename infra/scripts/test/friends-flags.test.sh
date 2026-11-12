#!/usr/bin/env bash
# M16 paired rollout: reject mismatches, exempt only absent pre-M16 rollback flags.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
. "$here/../lib/server-flags.sh"
read_server_env() { printf '%s\n' "$server_env"; }
check() {
  local label="$1" expected="$2" pattern="$3" result status=0
  shift 3
  result="$("$@" 2>&1)" || status=$?
  if [ "$status" != "$expected" ] || ! grep -Eq "$pattern" <<<"$result"; then
    echo "FAIL $label (status=$status expected=$expected): $result" >&2; exit 1
  fi
  echo "ok $label"
}
base_env=$'LOFT_FEATURES_NOTIFICATIONS=true\nLOFT_FEATURES_STUDIO_NOTICES=true\nLOFT_FEATURES_STUDIO_DESIGNS=true\nLOFT_FEATURES_STUDIO_PLAYLIST=true\nLOFT_FEATURES_STUDIOS=true\nLOFT_FEATURES_VOICE=true\nLOFT_FEATURES_PLAYBACK=true\nLOFT_FEATURES_PERFORM=true\nLOFT_FEATURES_BAG_LIBRARY=true'
for mode in deploy rollback; do
  for value in false yes ''; do
    server_env="$base_env"$'\nLOFT_FEATURES_FRIENDS='"$value"
    check "$mode rejects explicit friends=$value" 2 'friends off' server_flags_report fake 0123 "$mode"
  done
  server_env="$base_env"$'\nLOFT_FEATURES_FRIENDS=true'
  check "$mode accepts friends on" 0 'LOFT_FEATURES_FRIENDS=true' server_flags_report fake 0123 "$mode"
done
server_env="$base_env"
check 'deploy rejects absent friends env' 2 'friends off' server_flags_report fake 0123 deploy
check 'rollback accepts absent pre-M16 friends env' 0 'rollback.*FRIENDS absent' server_flags_report fake 0123 rollback

bundle_checks="$(sed -n '/^  for flag in PLAYBACK PERFORM.*; do$/,/^  done$/p' "$here/../smoke.sh")"
[ -n "$bundle_checks" ]
pass() { echo "$*"; }
fail() { echo "$*" >&2; exit 2; }
asset=/assets/fixture.js
base_bundle='VITE_FEATURE_NOTIFICATIONS:"true",VITE_FEATURE_STUDIO_NOTICES:"true",VITE_FEATURE_STUDIO_DESIGNS:"true",VITE_FEATURE_STUDIO_PLAYLIST:"true",VITE_FEATURE_PLAYBACK:"true",VITE_FEATURE_PERFORM:"true",VITE_FEATURE_BAG_LIBRARY:"true"'
for mode in deploy rollback; do
  for value in false yes ''; do
    entry="$base_bundle,VITE_FEATURE_FRIENDS:\"$value\""
    check "$mode rejects friends bundle=$value" 2 'FRIENDS off' eval "$bundle_checks"
  done
  entry="$base_bundle,VITE_FEATURE_FRIENDS:\"true\""
  check "$mode accepts friends bundle on" 0 'VITE_FEATURE_FRIENDS=true' eval "$bundle_checks"
done
entry="$base_bundle"; mode=deploy
check 'deploy rejects absent friends bundle' 2 'FRIENDS off' eval "$bundle_checks"
mode=rollback
check 'rollback accepts absent pre-M16 friends bundle' 0 'rollback.*FRIENDS absent' eval "$bundle_checks"

preflight="$(sed -n '/^for key in LOFT_FEATURES_STUDIOS /,/^done$/p' "$here/../deploy.sh")"
env_value() { [ "$1" != LOFT_FEATURES_FRIENDS ] || printf '%s' "$friends_override"; }
die() { echo "$*" >&2; exit 2; }
env_file=/dev/null
for friends_override in false yes; do
  check "preflight rejects friends=$friends_override" 2 'LOFT_FEATURES_FRIENDS' eval "$preflight"
done
friends_override=''
check 'preflight accepts friends compose default' 0 '^$' eval "$preflight"
echo 'friends-flags: all checks passed'
