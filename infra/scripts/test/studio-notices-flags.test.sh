#!/usr/bin/env bash
# M19 paired rollout: reject mismatches, exempt only absent pre-M19 rollback flags.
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
base_env=$'LOFT_FEATURES_NOTIFICATIONS=true\nLOFT_FEATURES_STUDIO_DESIGNS=true\nLOFT_FEATURES_STUDIO_PLAYLIST=true\nLOFT_FEATURES_STUDIOS=true\nLOFT_FEATURES_VOICE=true\nLOFT_FEATURES_PLAYBACK=true\nLOFT_FEATURES_PERFORM=true\nLOFT_FEATURES_BAG_LIBRARY=true\nLOFT_FEATURES_FRIENDS=true'
for mode in deploy rollback; do
  for value in false yes ''; do
    server_env="$base_env"$'\nLOFT_FEATURES_STUDIO_NOTICES='"$value"
    check "$mode rejects explicit studio-notices=$value" 2 'studio-notices off' server_flags_report fake 0123 "$mode"
  done
  server_env="$base_env"$'\nLOFT_FEATURES_STUDIO_NOTICES=true'
  check "$mode accepts studio-notices on" 0 'LOFT_FEATURES_STUDIO_NOTICES=true' server_flags_report fake 0123 "$mode"
done
server_env="$base_env"
check 'deploy rejects absent studio-notices env' 2 'studio-notices off' server_flags_report fake 0123 deploy
check 'rollback accepts absent pre-M19 studio-notices env' 0 'rollback.*STUDIO_NOTICES absent' server_flags_report fake 0123 rollback

bundle_checks="$(sed -n '/^  for flag in PLAYBACK PERFORM.*; do$/,/^  done$/p' "$here/../smoke.sh")"
[ -n "$bundle_checks" ]
pass() { echo "$*"; }
fail() { echo "$*" >&2; exit 2; }
asset=/assets/fixture.js
base_bundle='VITE_FEATURE_NOTIFICATIONS:"true",VITE_FEATURE_STUDIO_DESIGNS:"true",VITE_FEATURE_STUDIO_PLAYLIST:"true",VITE_FEATURE_PLAYBACK:"true",VITE_FEATURE_PERFORM:"true",VITE_FEATURE_BAG_LIBRARY:"true",VITE_FEATURE_FRIENDS:"true"'
for mode in deploy rollback; do
  for value in false yes ''; do
    entry="$base_bundle,VITE_FEATURE_STUDIO_NOTICES:\"$value\""
    check "$mode rejects studio-notices bundle=$value" 2 'STUDIO_NOTICES off' eval "$bundle_checks"
  done
  entry="$base_bundle,VITE_FEATURE_STUDIO_NOTICES:\"true\""
  check "$mode accepts studio-notices bundle on" 0 'VITE_FEATURE_STUDIO_NOTICES=true' eval "$bundle_checks"
done
entry="$base_bundle"; mode=deploy
check 'deploy rejects absent studio-notices bundle' 2 'STUDIO_NOTICES off' eval "$bundle_checks"
mode=rollback
check 'rollback accepts absent pre-M19 studio-notices bundle' 0 'rollback.*STUDIO_NOTICES absent' eval "$bundle_checks"

preflight="$(sed -n '/^for key in LOFT_FEATURES_STUDIOS /,/^done$/p' "$here/../deploy.sh")"
env_file="$(mktemp)"
trap 'rm -f "$env_file"' EXIT
env_value() { sed -n "s/^$1=//p" "$env_file" | tail -n 1; }
die() { echo "$*" >&2; exit 2; }
for notices_override in true false yes '' '""'; do
  printf 'LOFT_FEATURES_STUDIO_NOTICES=%s\n' "$notices_override" > "$env_file"
  if [ "$notices_override" = true ]; then
    check 'preflight accepts explicit studio-notices=true' 0 '^$' eval "$preflight"
  else
    check "preflight rejects studio-notices=$notices_override" 2 'LOFT_FEATURES_STUDIO_NOTICES' eval "$preflight"
  fi
done
: > "$env_file"
check 'preflight accepts absent studio-notices compose default' 0 '^$' eval "$preflight"
echo 'studio-notices-flags: all checks passed'
