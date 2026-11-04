# shellcheck shell=bash
# Feature flags of the deployed server (M4 final review I2, re-review N1). Sourced by deploy.sh and by
# infra/scripts/test/server-flags.test.sh; needs ssh, python3 and the caller's `ssh_opts` array.

# studios_state VALUE: "on" (unset = the application.yml/compose default true, or true), "off" (false) or "invalid".
# Case-insensitive, one pair of quotes allowed, like deploy.sh's LOFT_FEATURES_VOICE check.
studios_state() {
  local value
  value="$(sed -e 's/^"\(.*\)"$/\1/' -e "s/^'\(.*\)'$/\1/" <<<"$1" | tr '[:upper:]' '[:lower:]')"
  case "$value" in
    "" | true) echo on ;;
    false) echo off ;;
    *) echo invalid ;;
  esac
}

# read_server_env HOST CONTAINER_ID: the container's environment, one KEY=VALUE per line. Non-zero if it cannot be read.
# ssh joins its arguments with spaces and the remote shell splits them again, so the remote command goes as ONE
# string, and the template has no spaces in it (re-review N1: '{{range .Config.Env}}…' arrived as three words and
# docker failed with "unclosed action"). The container id is docker's hex id (nothing to quote).
read_server_env() {
  local host="$1" id="$2" json
  [[ "$id" =~ ^[0-9a-f]+$ ]] || return 1
  # shellcheck disable=SC2029,SC2154 # expanded here on purpose (one remote string); ssh_opts comes from the caller
  json="$(ssh "${ssh_opts[@]}" "$host" "docker inspect --format '{{json .Config.Env}}' $id")" || return 1
  python3 -c 'import json, sys
for entry in json.loads(sys.stdin.read()):
    print(entry)' <<<"$json"
}

# server_flags_report HOST CONTAINER_ID: prints the server's LOFT_FEATURES_* (and LOFT_STORAGE_KIND, M5) and decides.
#   0 = studios on; 1 = could not read the env (cosmetic: a warning, the deploy goes on); 2 = studios resolve off or
#   to an invalid value (the caller fails the deploy).
server_flags_report() {
  local host="$1" id="$2" env flag value studios
  if ! env="$(read_server_env "$host" "$id")"; then
    echo "deploy: WARNING: could not read the server's feature flags on $host (container ${id:-none}); the env file check before shipping still applies" >&2
    return 1
  fi
  for flag in LOFT_FEATURES_STUDIOS LOFT_FEATURES_VOICE LOFT_FEATURES_PLAYBACK LOFT_STORAGE_KIND; do
    value="$(sed -n "s/^$flag=//p" <<<"$env" | tail -n 1)"
    echo "deploy: server $flag=${value:-unset}"
  done
  studios="$(sed -n 's/^LOFT_FEATURES_STUDIOS=//p' <<<"$env" | tail -n 1)"
  if [ "$(studios_state "$studios")" != on ]; then
    echo "deploy: the running server has LOFT_FEATURES_STUDIOS=${studios} (studios off) while the web image has them on" >&2
    return 2
  fi
  return 0
}
