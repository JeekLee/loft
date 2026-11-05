#!/usr/bin/env bash
# Execute the production smoke SQL against disposable PostgreSQL (no running Loft stack is touched).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
. "$here/../lib/playback-smoke.sh"
# The status SQL must remain wired into the real post-deploy/rollback smoke.
grep -Fq 'hall_seed_smoke "$compose ${profiles[*]}"' "$here/../deploy.sh"
container="loft-hall-seed-smoke-$$"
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
out="$(hall_seed_smoke fake-compose)"
[[ "$out" = *'hall playlist count=2'* ]]
[[ "$out" = *'hall seed unavailable (older rollback schema)'* ]]
migrations=("$here"/../../../apps/server/setting/database/src/main/resources/db/migration/V*__hall_playlist_seed.sql)
[ "${#migrations[@]}" = 1 ]
sql <"${migrations[0]}"
[[ "$(hall_seed_smoke fake-compose)" = *'hall seed=pending'* ]]
sql <<'SQL'
INSERT INTO loft.hall_playlist_seeds (seed_key) VALUES ('hall-youtube-v1');
INSERT INTO loft.hall_playlist_seed_receipts (seed_key, video_id, outcome) VALUES
 ('hall-youtube-v1', 'bad00000001', 'skipped'), ('hall-youtube-v1', 'good0000001', 'added');
SQL
out="$(hall_seed_smoke fake-compose)"
[[ "$out" = *'hall seed=completed'* ]]
[[ "$out" = *'hall seed skipped video=bad00000001'* ]]
[[ "$out" != *'good0000001'* ]]
echo 'hall-seed-smoke: all checks passed'
