# shellcheck shell=bash
# R42: status-only storage probe and a key-safe Data API check. Sourced by deploy.sh.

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

# The request runs inside the server container, with its actual environment. Neither the key nor a URL containing
# it travels in ssh/docker argv or stdout; curl gets it through stdin, and response/error bodies are never printed.
youtube_key_smoke() {
  local compose_command="$1" response duration
  response="$(remote "$compose_command exec -T server sh -s" <<'REMOTE'
set +x
set -eu
if [ -z "${LOFT_YOUTUBE_API_KEY:-}" ]; then printf '%s' KEY_UNSET; exit 0; fi
printf 'url = "https://www.googleapis.com/youtube/v3/videos"\nget\ndata-urlencode = "part=contentDetails"\ndata-urlencode = "id=dQw4w9WgXcQ"\ndata-urlencode = "fields=items(id,contentDetails(duration))"\ndata-urlencode = "key=%s"\n' "$LOFT_YOUTUBE_API_KEY" |
  curl --config - --silent --fail --connect-timeout 2 --max-time 10
REMOTE
)" || { echo 'deploy: YouTube Data API FAIL' >&2; return 1; }
  if [ "$response" = KEY_UNSET ]; then echo 'deploy: YouTube Data API skipped (key unset)'; return 0; fi
  duration="$(python3 -c 'import json,re,sys
items=json.load(sys.stdin)["items"]
assert len(items)==1 and items[0]["id"]=="dQw4w9WgXcQ"
m=re.fullmatch(r"PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?",items[0]["contentDetails"]["duration"])
assert m
seconds=sum(int(n or 0)*factor for n,factor in zip(m.groups(),(3600,60,1)))
assert 0 < seconds <= 1200
print(seconds)' <<<"$response" 2>/dev/null)" || { echo 'deploy: YouTube Data API FAIL' >&2; return 1; }
  echo "deploy: YouTube Data API PASS (duration $duration s)"
}

# H1: no public endpoint. Read only counts and seed receipts through the existing deployment SSH/DB access.
hall_seed_smoke() {
  local compose_command="$1"
  remote "$compose_command exec -T postgres sh -s" <<'REMOTE'
set +x
set -eu
psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -At <<'SQL'
SELECT 'deploy: hall playlist count=' || count(*) FROM loft.playback_item WHERE channel_id = 'hall';
SELECT CASE WHEN to_regclass('loft.hall_playlist_seeds') IS NULL THEN 'false' ELSE 'true' END AS has_seed_tables \gset
\if :has_seed_tables
SELECT 'deploy: hall seed=' || CASE WHEN EXISTS (SELECT 1 FROM loft.hall_playlist_seeds WHERE seed_key = 'hall-youtube-v1') THEN 'completed' ELSE 'pending (see Hall seed startup log)' END;
SELECT 'deploy: hall seed skipped video=' || video_id FROM loft.hall_playlist_seed_receipts WHERE seed_key = 'hall-youtube-v1' AND outcome = 'skipped' ORDER BY attempted_at, video_id;
\else
SELECT 'deploy: hall seed unavailable (older rollback schema)';
\endif
SQL
REMOTE
}
