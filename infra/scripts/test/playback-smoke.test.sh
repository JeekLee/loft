#!/usr/bin/env bash
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
. "$here/../lib/playback-smoke.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir "$work/bin"
cat >"$work/bin/curl" <<'FAKE'
#!/usr/bin/env bash
if [ "${1:-}" = --config ]; then
  config="$(cat)"
  [[ "$*" != *"$LOFT_YOUTUBE_API_KEY"* ]] || exit 99
  [[ "$config" = *"key=$LOFT_YOUTUBE_API_KEY"* ]] || exit 98
  [[ "$config" = *'id=dQw4w9WgXcQ'* ]] || exit 97
fi
printf '%s' "$FAKE_RESPONSE"
if [[ " $* " = *' --write-out '* ]]; then printf '\n%s' "${FAKE_HTTP_STATUS:-200}"; fi
exit "${FAKE_STATUS:-0}"
FAKE
chmod +x "$work/bin/curl"
export PATH="$work/bin:$PATH"
remote() { [ "$*" = 'fake-compose exec -T server sh -s' ] || return 88; sh; }
export LOFT_YOUTUBE_API_KEY=test-secret-never-print
export FAKE_RESPONSE='{"items":[{"id":"dQw4w9WgXcQ","contentDetails":{"duration":"PT3M33S"}}]}'
out="$(youtube_key_smoke fake-compose)"
[[ "$out" = 'deploy: YouTube Data API PASS (duration 213 s)' ]]
[[ "$out" != *"$LOFT_YOUTUBE_API_KEY"* ]]
for FAKE_RESPONSE in '{"error":{"message":"test-secret-never-print"}}' '{"items":[]}' '{"items":[{"id":"wrong","contentDetails":{"duration":"PT3M33S"}}]}' '{"items":[{"id":"dQw4w9WgXcQ","contentDetails":{"duration":"live"}}]}'; do
  export FAKE_RESPONSE
  if out="$(youtube_key_smoke fake-compose 2>&1)"; then exit 1; fi
  [[ "$out" = 'deploy: YouTube Data API FAIL' ]]
done
export FAKE_STATUS=22 FAKE_RESPONSE=test-secret-never-print
if out="$(youtube_key_smoke fake-compose 2>&1)"; then exit 1; fi
[[ "$out" = 'deploy: YouTube Data API FAIL' ]]
unset LOFT_YOUTUBE_API_KEY
[[ "$(youtube_key_smoke fake-compose)" = 'deploy: YouTube Data API skipped (key unset)' ]]
export FAKE_STATUS=0 FAKE_RESPONSE='{"status":"UP"}'
[[ "$(storage_smoke http://forward)" = 'deploy: storage PASS' ]]
for FAKE_RESPONSE in '{"status":"DOWN"}' '{"status":"UP","components":{"secret":"hidden"}}' bad; do
  export FAKE_RESPONSE
  if out="$(storage_smoke http://forward 2>&1)"; then exit 1; fi
  [[ "$out" = 'deploy: storage FAIL' ]]
done
export FAKE_STATUS=22
if storage_smoke http://forward >/dev/null 2>&1; then exit 1; fi
# R45: only an HTTP 404 on rollback represents an unsupported older-image capability.
export FAKE_STATUS=0 FAKE_HTTP_STATUS=404 FAKE_RESPONSE='<html>Not Found</html>'
if out="$(storage_smoke http://forward deploy 2>&1)"; then exit 1; fi
[[ "$out" = 'deploy: storage FAIL' ]]
out="$(storage_smoke http://forward rollback)"
[[ "$out" = *'storage group unavailable (HTTP 404); skipped for older rollback image'* ]]
for FAKE_HTTP_STATUS in 401 403 500 503; do
  export FAKE_HTTP_STATUS
  for test_mode in deploy rollback; do
    if out="$(storage_smoke http://forward "$test_mode" 2>&1)"; then exit 1; fi
    [[ "$out" = 'deploy: storage FAIL' ]]
  done
done
export FAKE_HTTP_STATUS=200
for FAKE_RESPONSE in '{"status":"DOWN"}' bad; do
  export FAKE_RESPONSE
  if storage_smoke http://forward rollback >/dev/null 2>&1; then exit 1; fi
done
# Even a partial 404 response cannot excuse a failed transport.
export FAKE_STATUS=7 FAKE_HTTP_STATUS=404
if storage_smoke http://forward rollback >/dev/null 2>&1; then exit 1; fi
export FAKE_STATUS=0 FAKE_HTTP_STATUS=200 FAKE_RESPONSE='{"status":"UP"}'
[[ "$(storage_smoke http://forward rollback)" = 'deploy: storage PASS' ]]
echo 'playback-smoke: all checks passed'

# Exercise deploy.sh's actual wiring: both deploy and rollback probe storage and pass the actual mode.
# The old image can inherit playback=true from retained compose, so a dark-flag stub is insufficient.
source <(sed -n '/^smoke() {/,/^}/p' "$here/../deploy.sh")
smoke_calls="$work/smoke-calls"
ssh_calls="$work/ssh-calls"
ssh_opts=() profiles=()
host=fake-vm compose=fake-compose remote_dir=/fake armed=0 mode=deploy
note() { :; }
die() { echo "$*" >&2; exit 1; }
remote() {
  case "$*" in
    *'ps -q server') echo 0123abcdef ;;
    *'docker inspect --format'*) echo 172.18.0.4 ;;
    *'LOFT_WS_ALLOWED_ORIGINS'*) echo https://example.test ;;
    *) return 91 ;;
  esac
}
ssh() { printf '%s\n' "$*" >>"$ssh_calls"; }
python3() { echo 31234; }
curl() { return 0; }
bash() { return 0; }
docker() { return 1; }
kill() { :; }
storage_smoke() { echo "storage $1 ${2:-missing-mode}" >>"$smoke_calls"; }
youtube_key_smoke() { echo "youtube $1" >>"$smoke_calls"; }
hall_seed_smoke() { echo "hall $1" >>"$smoke_calls"; }
# env flag parsing is production code, too.
source "$here/../lib/server-flags.sh"
# The smoke must probe storage in either mode.
smoke test-tag 'test version'
mode=rollback
smoke old-tag 'older rollback image'
grep -q '^storage http://127.0.0.1:31234 deploy$' "$smoke_calls"
grep -q '^storage http://127.0.0.1:31234 rollback$' "$smoke_calls"
[ "$(grep -c '^youtube fake-compose' "$smoke_calls")" = 2 ]
[ "$(grep -c '^hall fake-compose' "$smoke_calls")" = 2 ]
grep -q -- '-L 127.0.0.1:31234:172.18.0.4:8080' "$ssh_calls"
echo 'deploy playback smoke wiring: all checks passed'
