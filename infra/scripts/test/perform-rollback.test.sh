#!/usr/bin/env bash
# R35: old pre-M6 targets may lack perform entirely; explicit off is never a rollback exemption.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
. "$here/../lib/server-flags.sh"
bundle_checks="$(sed -n '/^  for flag in PERFORM MESSAGES STUDIO_EVENTS; do$/,/^  done$/p' "$here/../smoke.sh")"
[ -n "$bundle_checks" ]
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
asset=/assets/old-pre-M6.js
# Faithful pre-M6 emitted env surface: voice ON, no perform (or messages) build flag.
old_bundle='VITE_FEATURE_VOICE:"true"'
entry="$old_bundle"
mode=rollback
check "pre-M6 rollback skips only absent bundle perform" 0 "rollback.*PERFORM.*absent.*skip" eval "$bundle_checks"
mode=deploy
check "normal deploy rejects pre-M6 bundle" 2 "PERFORM off" eval "$bundle_checks"

for mode in deploy rollback; do
  for value in false yes '""'; do
    entry="VITE_FEATURE_PERFORM:$value,VITE_FEATURE_MESSAGES:\"true\",VITE_FEATURE_STUDIO_EVENTS:\"true\""
    check "$mode refuses present bundle perform=$value" 2 "PERFORM off" eval "$bundle_checks"
  done
  entry='VITE_FEATURE_PERFORM:"true",VITE_FEATURE_MESSAGES:"true",VITE_FEATURE_STUDIO_EVENTS:"true"'
  check "$mode accepts perform ON bundle" 0 "VITE_FEATURE_PERFORM=true" eval "$bundle_checks"

  # Faithful old docker inspect env surface (M5): no LOFT_FEATURES_PERFORM entry.
  server_env=$'LOFT_FEATURES_VOICE=true'
  if [ "$mode" = rollback ]; then
    check "old server rollback skips absent perform" 0 "rollback.*PERFORM.*absent.*skip" server_flags_report fake-vm 0123 "$mode"
  else
    check "normal deploy requires server perform" 2 "perform off" server_flags_report fake-vm 0123 "$mode"
  fi
  for value in false yes ""; do
    server_env=$'LOFT_FEATURES_VOICE=true\nLOFT_FEATURES_MESSAGES=true\nLOFT_FEATURES_PERFORM='"$value"
    check "$mode refuses present server perform=${value:-empty}" 2 "perform off" server_flags_report fake-vm 0123 "$mode"
  done
  server_env=$'LOFT_FEATURES_VOICE=true\nLOFT_FEATURES_PERFORM=true\nLOFT_FEATURES_MESSAGES=true\nLOFT_FEATURES_STUDIO_EVENTS=true'
  check "$mode accepts perform ON server" 0 "LOFT_FEATURES_PERFORM=true" server_flags_report fake-vm 0123 "$mode"
  server_env=$'LOFT_FEATURES_VOICE=false'
  check "$mode still refuses voice off" 2 "voice off" server_flags_report fake-vm 0123 "$mode"
done

# Both HTTP paths receive mode, and rollback checks server flags before its unchanged full smoke.
grep -Fq '"${ws_origin:-https://loft.jeeklee.com}" "$mode"' "$here/../deploy.sh"
grep -Fq 'smoke.sh https://loft.jeeklee.com https://loft.jeeklee.com "$mode"' "$here/../deploy.sh"
grep -Fq 'server_flags_report "$host" "$id" "$mode"' "$here/../deploy.sh"
rollback="$(sed -n '/^if \[ "$mode" = rollback \]; then$/,/^fi$/p' "$here/../deploy.sh")"
[[ "$rollback" = *$'  server_flags\n  smoke '* ]]
echo 'perform-rollback: all checks passed'
