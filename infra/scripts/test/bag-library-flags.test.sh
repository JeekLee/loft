#!/usr/bin/env bash
# M14 paired rollout: reject mismatches, exempt only absent pre-M14 rollback flags.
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
base_env=$'LOFT_FEATURES_NOTIFICATIONS=true\nLOFT_FEATURES_STUDIO_NOTICES=true\nLOFT_FEATURES_STUDIO_DESIGNS=true\nLOFT_FEATURES_STUDIO_PLAYLIST=true\nLOFT_FEATURES_STUDIOS=true\nLOFT_FEATURES_VOICE=true\nLOFT_FEATURES_PLAYBACK=true\nLOFT_FEATURES_PERFORM=true\nLOFT_FEATURES_FRIENDS=true'
for mode in deploy rollback; do
  for value in false yes ''; do
    server_env="$base_env"$'\nLOFT_FEATURES_BAG_LIBRARY='"$value"
    check "$mode rejects explicit bag=$value" 2 'bag library off' server_flags_report fake 0123 "$mode"
  done
  server_env="$base_env"$'\nLOFT_FEATURES_BAG_LIBRARY=true'
  check "$mode accepts bag on" 0 'LOFT_FEATURES_BAG_LIBRARY=true' server_flags_report fake 0123 "$mode"
done
server_env="$base_env"
check 'deploy rejects absent bag env' 2 'bag library off' server_flags_report fake 0123 deploy
check 'rollback accepts absent pre-M14 bag env' 0 'rollback.*BAG_LIBRARY absent' server_flags_report fake 0123 rollback

bundle_checks="$(sed -n '/^  for flag in PLAYBACK PERFORM.*; do$/,/^  done$/p' "$here/../smoke.sh")"
[ -n "$bundle_checks" ]
pass() { echo "$*"; }
fail() { echo "$*" >&2; exit 2; }
asset=/assets/fixture.js
base_bundle='VITE_FEATURE_NOTIFICATIONS:"true",VITE_FEATURE_STUDIO_NOTICES:"true",VITE_FEATURE_STUDIO_DESIGNS:"true",VITE_FEATURE_STUDIO_PLAYLIST:"true",VITE_FEATURE_PLAYBACK:"true",VITE_FEATURE_PERFORM:"true",VITE_FEATURE_FRIENDS:"true"'
for mode in deploy rollback; do
  for value in false yes ''; do
    entry="$base_bundle,VITE_FEATURE_BAG_LIBRARY:\"$value\""
    check "$mode rejects bag bundle=$value" 2 'BAG_LIBRARY off' eval "$bundle_checks"
  done
  entry="$base_bundle,VITE_FEATURE_BAG_LIBRARY:\"true\""
  check "$mode accepts bag bundle on" 0 'VITE_FEATURE_BAG_LIBRARY=true' eval "$bundle_checks"
done
entry="$base_bundle"; mode=deploy
check 'deploy rejects absent bag bundle' 2 'BAG_LIBRARY off' eval "$bundle_checks"
mode=rollback
check 'rollback accepts absent pre-M14 bag bundle' 0 'rollback.*BAG_LIBRARY absent' eval "$bundle_checks"

preflight="$(sed -n '/^for key in LOFT_FEATURES_STUDIOS /,/^done$/p' "$here/../deploy.sh")"
env_value() { [ "$1" != LOFT_FEATURES_BAG_LIBRARY ] || printf '%s' "$bag_override"; }
die() { echo "$*" >&2; exit 2; }
env_file=/dev/null
for bag_override in false yes; do
  check "preflight rejects bag=$bag_override" 2 'LOFT_FEATURES_BAG_LIBRARY' eval "$preflight"
done
bag_override=''
check 'preflight accepts bag compose default' 0 '^$' eval "$preflight"
echo 'bag-library-flags: all checks passed'
