# shellcheck shell=bash
# R42: status-only storage probe probe. Sourced by deploy.sh.

storage_smoke() {
  local base="$1" mode="${2:-deploy}" response status
  response="$(curl -sS --connect-timeout 3 --max-time 20 --write-out '\n%{http_code}' "$base/actuator/health/storage")" || {
    echo 'deploy: storage FAIL' >&2; return 1;
  }
  status="${response##*$'\n'}"
  response="${response%$'\n'*}"
  if [ "$status" = 404 ] && [ "$mode" = rollback ]; then
    echo 'deploy: storage group unavailable (HTTP 404); skipped for older rollback image'
    return 0
  fi
  if [ "$status" != 200 ] || ! python3 -c 'import json,sys; assert json.load(sys.stdin) == {"status":"UP"}' <<<"$response" 2>/dev/null; then
    echo 'deploy: storage FAIL' >&2; return 1
  fi
  echo 'deploy: storage PASS'
}

# The hall starts empty; admins add tracks through the normal API.
hall_playlist_smoke() {
  local compose_command="$1"
  remote "$compose_command exec -T postgres sh -s" <<'REMOTE'
set +x
set -eu
psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -At <<'SQL'
SELECT 'deploy: hall playlist count=' || count(*) FROM loft.playback_item WHERE channel_id = 'hall';
SQL
REMOTE
}
