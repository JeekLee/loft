#!/usr/bin/env bash
# M22 LAUNCH (serverB m4): rollback to a pre-M22 target may lack the messages flag entirely (server env and web bundle);
# an explicit off/empty value is never a rollback exemption, and a normal deploy always requires messages on.
#   bash infra/scripts/test/messages-rollback.test.sh
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
. "$here/../lib/server-flags.sh"
bundle_checks="$(sed -n '/^  for flag in PERFORM MESSAGES STUDIO_EVENTS; do$/,/^  done$/p' "$here/../smoke.sh")"
[ -n "$bundle_checks" ] || { echo "FAIL smoke.sh must check the messages bundle flag" >&2; exit 1; }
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
asset=/assets/old-pre-M22.js
# Faithful pre-M22 (and pre-LAUNCH) emitted env surface: voice and perform on, messages never set at build time.
entry='VITE_FEATURE_VOICE:"true",VITE_FEATURE_PERFORM:"true"'
mode=rollback
check "pre-M22 rollback skips only absent bundle messages" 0 "rollback.*MESSAGES.*absent.*pre-M22.*skip" eval "$bundle_checks"
mode=deploy
check "normal deploy rejects a bundle without messages" 2 "MESSAGES off" eval "$bundle_checks"

for mode in deploy rollback; do
  for value in false yes '""'; do
    entry="VITE_FEATURE_PERFORM:\"true\",VITE_FEATURE_MESSAGES:$value"
    check "$mode refuses present bundle messages=$value" 2 "MESSAGES off" eval "$bundle_checks"
  done
  entry='VITE_FEATURE_PERFORM:"true",VITE_FEATURE_MESSAGES:"true",VITE_FEATURE_STUDIO_EVENTS:"true"'
  check "$mode accepts messages ON bundle" 0 "VITE_FEATURE_MESSAGES=true" eval "$bundle_checks"

  # Faithful pre-M22 docker inspect env surface: voice and perform, no LOFT_FEATURES_MESSAGES entry.
  server_env=$'LOFT_FEATURES_VOICE=true\nLOFT_FEATURES_PERFORM=true'
  if [ "$mode" = rollback ]; then
    check "pre-M22 server rollback skips absent messages" 0 "rollback.*MESSAGES.*absent.*skip" server_flags_report fake-vm 0123 "$mode"
  else
    check "normal deploy requires server messages" 2 "messages off" server_flags_report fake-vm 0123 "$mode"
  fi
  for value in false yes ""; do
    server_env=$'LOFT_FEATURES_VOICE=true\nLOFT_FEATURES_PERFORM=true\nLOFT_FEATURES_STUDIO_EVENTS=true\nLOFT_FEATURES_MESSAGES='"$value"
    check "$mode refuses present server messages=${value:-empty}" 2 "messages off" server_flags_report fake-vm 0123 "$mode"
  done
  server_env=$'LOFT_FEATURES_VOICE=true\nLOFT_FEATURES_PERFORM=true\nLOFT_FEATURES_MESSAGES=true\nLOFT_FEATURES_STUDIO_EVENTS=true'
  check "$mode accepts messages ON server" 0 "LOFT_FEATURES_MESSAGES=true" server_flags_report fake-vm 0123 "$mode"
done

# The launch pairs both halves: the web image's build-time gate and compose's server default.
repo_root="$here/../../.."
grep -qx 'ARG VITE_FEATURE_MESSAGES=true' "$repo_root/apps/web/Dockerfile"
grep -qx 'ENV VITE_FEATURE_MESSAGES=${VITE_FEATURE_MESSAGES}' "$repo_root/apps/web/Dockerfile"
grep -qx '      LOFT_FEATURES_MESSAGES: ${LOFT_FEATURES_MESSAGES:-true}' "$repo_root/infra/compose.prod.yml"
grep -Fq 'for key in LOFT_FEATURES_VOICE LOFT_FEATURES_PERFORM LOFT_FEATURES_MESSAGES LOFT_FEATURES_STUDIO_EVENTS; do' "$here/../deploy.sh"
echo 'messages-rollback: all checks passed'
