#!/usr/bin/env bash
# Execute the production smoke SQL against disposable PostgreSQL (no running Loft stack is touched).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
. "$here/../lib/playback-smoke.sh"
# The status SQL must remain wired into the real post-deploy/rollback smoke.
grep -Fq 'hall_playlist_smoke "$compose ${profiles[*]}"' "$here/../deploy.sh"
container="loft-hall-playlist-smoke-$$"
trap 'docker rm -f "$container" >/dev/null 2>&1 || true' EXIT
docker run -d --rm --name "$container" -e POSTGRES_USER=loft -e POSTGRES_DB=loft -e POSTGRES_PASSWORD=loft postgres:17 >/dev/null
for _ in $(seq 1 60); do
  docker exec "$container" pg_isready -h 127.0.0.1 -U loft -d loft -q 2>/dev/null && break
  sleep 1
done
sql() { docker exec -i "$container" psql -X -v ON_ERROR_STOP=1 -U loft -d loft >/dev/null; }
remote() {
  [ "$*" = 'fake-compose exec -T postgres sh -s' ] || return 88
  docker exec -i "$container" sh
}
sql <<'SQL'
CREATE SCHEMA loft;
CREATE TABLE loft.playback_item (channel_id text);
INSERT INTO loft.playback_item VALUES ('hall'), ('hall'), ('studio:public-1');
SQL
out="$(hall_playlist_smoke fake-compose)"
[[ "$out" = *'hall playlist count=2'* ]]
echo 'hall-playlist-smoke: all checks passed'
