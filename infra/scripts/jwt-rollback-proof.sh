#!/usr/bin/env bash
# Historical pre-cutover proof, retired after V45; retained only as a record.
set -euo pipefail
set +x
die() { echo "$1" >&2; exit 1; }
die 'obsolete after V45: images older than 051bce05 cannot boot on this schema; see ADR-0053'
umask 077
[[ ${1:-} == --disposable-drill ]] || die 'Requires --disposable-drill; see docs/runbooks/jwt-rollback-proof.md'
[[ ${DOCKER_HOST:-unix:///var/run/docker.sock} == unix:///var/run/docker.sock ]] || die 'Local Docker only'
[[ $(docker context show) == default ]] || die 'Default local Docker context required'
for name in OLD_SERVER OLD_WEB NEW_SERVER NEW_WEB NEW_SHA OLD_SHA; do
  [[ -n ${!name:-} ]] || die "Missing $name"
done
for image in "$OLD_SERVER" "$OLD_WEB" "$NEW_SERVER" "$NEW_WEB"; do
  [[ $image =~ @sha256:[0-9a-f]{64}$ ]] || die 'Pin all four images by digest'
done
[[ $OLD_SHA =~ ^[0-9a-f]{40}$ && $NEW_SHA =~ ^[0-9a-f]{40}$ ]] || die 'Full Git SHAs required'
root=$(cd "$(dirname "$0")/../.." && pwd)
scratch=$(mktemp -d /tmp/loft-jwt-proof.XXXXXXXX)
project="loft-jwt-proof-$(basename "$scratch" | tr '[:upper:].' '[:lower:]-')"
export OLD_SERVER OLD_WEB NEW_SERVER NEW_WEB
export PROOF_SERVER=$OLD_SERVER PROOF_WEB=$OLD_WEB
export PROOF_KID=disposable-initial
export PROOF_STATE=$scratch
# Generated locally; never inherited from production, printed, or passed in command arguments.
openssl rand -hex 32 > "$scratch/db-password"
openssl rand -hex 32 > "$scratch/redis-password"
openssl rand -base64 48 > "$scratch/active-key"
openssl rand -base64 48 > "$scratch/next-key"
# Compose file secrets are bind mounts: arbitrary image UIDs need read permission.
# The containing host directory stays 0700; these are disposable drill secrets only.
chmod 0444 "$scratch/db-password" "$scratch/redis-password" "$scratch/active-key" "$scratch/next-key"
compose() { env -u COMPOSE_FILE -u COMPOSE_PROFILES docker compose --env-file /dev/null -p "$project" -f "$root/infra/compose.jwt-proof.yml" "$@"; }
cleanup() { compose down -v --remove-orphans >/dev/null 2>&1 || true; rm -rf "$scratch"; }
trap cleanup EXIT
evidence=${PROOF_EVIDENCE:-"$PWD/jwt-proof-evidence-$(date -u +%Y%m%dT%H%M%SZ).txt"}
[[ ! -e $evidence ]] || die 'Evidence file already exists'
printf 'NOT PASSED until final PASS\nold_sha=%s\nnew_sha=%s\nold_server=%s\nold_web=%s\nnew_server=%s\nnew_web=%s\n' \
  "$OLD_SHA" "$NEW_SHA" "$OLD_SERVER" "$OLD_WEB" "$NEW_SERVER" "$NEW_WEB" > "$evidence"
sql() { compose exec -T postgres psql -X -v ON_ERROR_STOP=1 -U proof -d proof -Atc "$1"; }
boot() {
  compose up -d --no-build --wait --wait-timeout 180 > /dev/null 2>&1 || die 'Boot/health failed; proof failed (no config bypass allowed)'
  address=$(compose port web 80)
  export PROOF_URL="http://$address"
}
check() {
  # The probe prints ONLY stage names/status, never cookies, bodies, headers, or URLs.
  node "$root/infra/scripts/jwt-rollback-probe.mjs" "$1" "$scratch" >> "$evidence"
}
snapshot() {
  sql "SELECT md5(coalesce(string_agg((to_jsonb(u) - 'last_login_at' - 'version')::text, ',' ORDER BY id), '')) FROM loft.users u WHERE email IN ('seed@proof.loft.test', 'onboard@proof.loft.test')" > "$scratch/users-$1"
  sql "SELECT version || ':' || checksum FROM loft.flyway_schema_history WHERE success ORDER BY installed_rank" > "$scratch/history-$1"
  printf 'schema_%s=%s\n' "$1" "$(sql 'SELECT max(installed_rank) FROM loft.flyway_schema_history')" >> "$evidence"
}
boot
check old-seed
snapshot old
[[ $(sql 'SELECT count(*) > 0 FROM loft.spring_session') == t ]] || die 'Old login did not persist a session'
compose stop server web > /dev/null
export PROOF_SERVER=$NEW_SERVER PROOF_WEB=$NEW_WEB
boot
[[ $(sql "SELECT to_regclass('loft.spring_session') IS NOT NULL AND to_regclass('loft.spring_session_attributes') IS NOT NULL") == t ]] || die 'Session tables dropped'
[[ $(sql 'SELECT (SELECT count(*) FROM loft.spring_session) + (SELECT count(*) FROM loft.spring_session_attributes)') == 0 ]] || die 'Cutover migration did not clear sessions'
snapshot new
cmp -s "$scratch/users-old" "$scratch/users-new" || die 'User/auth_version data changed'
check jwt-flow
compose stop server web > /dev/null
# Remove ONLY family/OAuth namespaces, no FLUSHDB or cross-service keys. Output count only.
# Expansion deliberately happens inside the isolated Redis container, not the host.
# shellcheck disable=SC2016
compose exec -T redis sh -ec 'export REDISCLI_AUTH=$(cat /run/secrets/redis-password); redis-cli --scan --pattern "loft:auth:v1:*" | while IFS= read -r key; do case "$key" in loft:auth:v1:family:*|loft:auth:v1:oauth:*) redis-cli UNLINK "$key" ;; esac; done' \
  | awk '{count += $1} END {print "auth_keys_removed=" count+0}' >> "$evidence"
export PROOF_SERVER=$OLD_SERVER PROOF_WEB=$OLD_WEB
boot
check rollback-login
compose restart server > /dev/null
boot
check rollback-restart
snapshot rollback
cmp -s "$scratch/history-new" "$scratch/history-rollback" || die 'Rollback changed migration history'
cmp -s "$scratch/users-old" "$scratch/users-rollback" || die 'Rollback changed seeded business/auth_version data'
[[ $(sql 'SELECT count(*) > 0 FROM loft.spring_session') == t ]] || die 'Rollback login missing'
compose stop server web > /dev/null
# Auditable forward cutover cleanup; never edit migration history/checksums.
sql 'BEGIN; DELETE FROM loft.spring_session_attributes; DELETE FROM loft.spring_session; COMMIT;' > /dev/null
printf 'forward_session_cleanup=executed_while_server_stopped\n' >> "$evidence"
chmod u+w "$scratch/active-key"
cp "$scratch/next-key" "$scratch/active-key"
chmod 0444 "$scratch/active-key"
export PROOF_KID=disposable-forward
export PROOF_SERVER=$NEW_SERVER PROOF_WEB=$NEW_WEB
boot
check forward
snapshot forward
cmp -s "$scratch/history-new" "$scratch/history-forward" || die 'Forward changed migration history'
cmp -s "$scratch/users-old" "$scratch/users-forward" || die 'Forward changed seeded business/auth_version data'
printf 'PASS: old/new/rollback/restart/forward with same DB; no history overrides\n' >> "$evidence"
echo "Proof evidence: $evidence"
