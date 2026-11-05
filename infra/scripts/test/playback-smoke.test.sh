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
echo 'playback-smoke: all checks passed'

# Exercise deploy.sh's actual smoke wiring with a private-container SSH forward and both playback flag states.
# The stubs make every action hermetic; only the storage helper should be skipped for an old dark rollback.
source <(sed -n '/^smoke() {/,/^}/p' "$here/../deploy.sh")
smoke_calls="$work/smoke-calls"
ssh_calls="$work/ssh-calls"
ssh_opts=() profiles=()
host=fake-vm compose=fake-compose remote_dir=/fake armed=0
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
read_server_env() { echo "LOFT_FEATURES_PLAYBACK=$test_playback"; }
ssh() { printf '%s\n' "$*" >>"$ssh_calls"; }
python3() { echo 31234; }
curl() { return 0; }
bash() { return 0; }
docker() { return 1; }
kill() { :; }
storage_smoke() { echo "storage $1" >>"$smoke_calls"; }
youtube_key_smoke() { echo "youtube $1" >>"$smoke_calls"; }
# env flag parsing is production code, too.
source "$here/../lib/server-flags.sh"
# Keep this test's sanitized env fixture instead of the real SSH env reader.
read_server_env() { echo "LOFT_FEATURES_PLAYBACK=$test_playback"; }
test_playback=true
smoke test-tag 'test version'
test_playback=false
smoke old-tag 'dark rollback'
[ "$(grep -c '^storage http://127.0.0.1:31234$' "$smoke_calls")" = 1 ]
[ "$(grep -c '^youtube fake-compose' "$smoke_calls")" = 2 ]
grep -q -- '-L 127.0.0.1:31234:172.18.0.4:8080' "$ssh_calls"
echo 'deploy playback smoke wiring: all checks passed'
