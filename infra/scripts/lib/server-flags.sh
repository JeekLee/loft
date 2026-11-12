# shellcheck shell=bash
# Feature flags of the deployed server (M4 final review I2, re-review N1; M3 final review I1). Sourced by deploy.sh and by
# infra/scripts/test/server-flags.test.sh; needs ssh, python3 and the caller's `ssh_opts` array.

# flag_state VALUE: "on" (true), "off" (false), "unset" (empty) or "invalid". Case-insensitive, one pair of quotes
# allowed (compose strips them; Spring turns a flag on only for `true`, any case).
flag_state() {
  local value
  value="$(sed -e 's/^"\(.*\)"$/\1/' -e "s/^'\(.*\)'$/\1/" <<<"$1" | tr '[:upper:]' '[:lower:]')"
  case "$value" in
    "") echo unset ;;
    true) echo on ;;
    false) echo off ;;
    *) echo invalid ;;
  esac
}

# env_flag_state VALUE: a LOFT_FEATURES_* value from .env.prod. Unset means compose.prod.yml's default, which is true
# for studios (M4), voice (M3), playback (M5), perform (M6), bag library (M14) and friends (M16), studio playlist (M17), studio designs (M18) and studio notices (M19) and notifications (M20), so it resolves "on"; otherwise like flag_state.
env_flag_state() {
  local state
  state="$(flag_state "$1")"
  [ "$state" = unset ] && echo on || echo "$state"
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

# server_flags_report HOST CONTAINER_ID [deploy|rollback]: prints the server's LOFT_FEATURES_* (and LOFT_STORAGE_KIND, M5) and decides.
#   0 = studios, voice, playback, perform, bag library, friends, studio playlist, studio designs, studio notices and notifications on; 1 = could not read the env (cosmetic: a warning, the deploy goes on); 2 = a flag resolves
#   off or to an invalid value (the caller fails the deploy: the web image has all ten on at build time).
# Unset in the container means application.yml's default: studios/playback/bag/friends/playlist/designs/notices/notifications true, voice/perform false (a bare jar without LiveKit must
# start). compose.prod.yml always passes all ten, so an unset voice/perform only shows up on a VM that differs.
# M14/M16/M17/M18/M19/M20: require explicit bag/friends/playlist/designs/notices/notifications flags on deploy, since older images defaulted off.
# Rollback alone tolerates missing perform/bag/friends/playlist/designs/notices/notifications entries from pre-M6/pre-M14/pre-M16/pre-M17/pre-M18/pre-M19/pre-M20 targets; a present empty/off/invalid entry fails.
server_flags_report() {
  local host="$1" id="$2" mode="${3:-deploy}" env flag value studios voice playback perform bag friends playlist designs notices notifications status=0
  if ! env="$(read_server_env "$host" "$id")"; then
    echo "deploy: WARNING: could not read the server's feature flags on $host (container ${id:-none}); the env file check before shipping still applies" >&2
    return 1
  fi
  for flag in LOFT_FEATURES_STUDIOS LOFT_FEATURES_VOICE LOFT_FEATURES_PLAYBACK LOFT_FEATURES_PERFORM LOFT_FEATURES_BAG_LIBRARY LOFT_FEATURES_FRIENDS LOFT_FEATURES_STUDIO_PLAYLIST LOFT_FEATURES_STUDIO_DESIGNS LOFT_FEATURES_STUDIO_NOTICES LOFT_FEATURES_NOTIFICATIONS LOFT_STORAGE_KIND; do
    value="$(sed -n "s/^$flag=//p" <<<"$env" | tail -n 1)"
    echo "deploy: server $flag=${value:-unset}"
  done
  studios="$(sed -n 's/^LOFT_FEATURES_STUDIOS=//p' <<<"$env" | tail -n 1)"
  case "$(flag_state "$studios")" in
    on | unset) ;;
    *)
      echo "deploy: the running server has LOFT_FEATURES_STUDIOS=${studios} (studios off) while the web image has them on" >&2
      status=2
      ;;
  esac
  voice="$(sed -n 's/^LOFT_FEATURES_VOICE=//p' <<<"$env" | tail -n 1)"
  if [ "$(flag_state "$voice")" != on ]; then
    echo "deploy: the running server has LOFT_FEATURES_VOICE=${voice:-unset} (voice off) while the web image has it on" >&2
    status=2
  fi
  playback="$(sed -n 's/^LOFT_FEATURES_PLAYBACK=//p' <<<"$env" | tail -n 1)"
  case "$(flag_state "$playback")" in
    on | unset) ;;
    *) echo "deploy: the running server has LOFT_FEATURES_PLAYBACK=$playback (playback off) while the web image has it on" >&2; status=2 ;;
  esac
  perform="$(sed -n 's/^LOFT_FEATURES_PERFORM=//p' <<<"$env" | tail -n 1)"
  if [ "$mode" = rollback ] && ! grep -q '^LOFT_FEATURES_PERFORM=' <<<"$env"; then
    echo "deploy: rollback: LOFT_FEATURES_PERFORM absent in pre-M6 server env; skipping only perform flag check"
  elif [ "$(flag_state "$perform")" != on ]; then
    echo "deploy: the running server has LOFT_FEATURES_PERFORM=${perform:-unset} (perform off) while the web image has it on" >&2
    status=2
  fi
  bag="$(sed -n 's/^LOFT_FEATURES_BAG_LIBRARY=//p' <<<"$env" | tail -n 1)"
  if [ "$mode" = rollback ] && ! grep -q '^LOFT_FEATURES_BAG_LIBRARY=' <<<"$env"; then
    echo "deploy: rollback: LOFT_FEATURES_BAG_LIBRARY absent in pre-M14 server env; skipping only bag library flag check"
  elif [ "$(flag_state "$bag")" != on ]; then
    echo "deploy: the running server has LOFT_FEATURES_BAG_LIBRARY=${bag:-unset} (bag library off) while the web image has it on" >&2
    status=2
  fi
  friends="$(sed -n 's/^LOFT_FEATURES_FRIENDS=//p' <<<"$env" | tail -n 1)"
  if [ "$mode" = rollback ] && ! grep -q '^LOFT_FEATURES_FRIENDS=' <<<"$env"; then
    echo "deploy: rollback: LOFT_FEATURES_FRIENDS absent in pre-M16 server env; skipping only friends flag check"
  elif [ "$(flag_state "$friends")" != on ]; then
    echo "deploy: the running server has LOFT_FEATURES_FRIENDS=${friends:-unset} (friends off) while the web image has it on" >&2
    status=2
  fi
  playlist="$(sed -n 's/^LOFT_FEATURES_STUDIO_PLAYLIST=//p' <<<"$env" | tail -n 1)"
  if [ "$mode" = rollback ] && ! grep -q '^LOFT_FEATURES_STUDIO_PLAYLIST=' <<<"$env"; then
    echo "deploy: rollback: LOFT_FEATURES_STUDIO_PLAYLIST absent in pre-M17 server env; skipping only studio playlist flag check"
  elif [ "$(flag_state "$playlist")" != on ]; then
    echo "deploy: the running server has LOFT_FEATURES_STUDIO_PLAYLIST=${playlist:-unset} (studio-playlist off) while the web image has it on" >&2
    status=2
  fi
  designs="$(sed -n 's/^LOFT_FEATURES_STUDIO_DESIGNS=//p' <<<"$env" | tail -n 1)"
  if [ "$mode" = rollback ] && ! grep -q '^LOFT_FEATURES_STUDIO_DESIGNS=' <<<"$env"; then
    echo "deploy: rollback: LOFT_FEATURES_STUDIO_DESIGNS absent in pre-M18 server env; skipping only studio designs flag check"
  elif [ "$(flag_state "$designs")" != on ]; then
    echo "deploy: the running server has LOFT_FEATURES_STUDIO_DESIGNS=${designs:-unset} (studio-designs off) while the web image has it on" >&2
    status=2
  fi
  notices="$(sed -n 's/^LOFT_FEATURES_STUDIO_NOTICES=//p' <<<"$env" | tail -n 1)"
  if [ "$mode" = rollback ] && ! grep -q '^LOFT_FEATURES_STUDIO_NOTICES=' <<<"$env"; then
    echo "deploy: rollback: LOFT_FEATURES_STUDIO_NOTICES absent in pre-M19 server env; skipping only studio notices flag check"
  elif [ "$(flag_state "$notices")" != on ]; then
    echo "deploy: the running server has LOFT_FEATURES_STUDIO_NOTICES=${notices:-unset} (studio-notices off) while the web image has it on" >&2
    status=2
  fi
  notifications="$(sed -n 's/^LOFT_FEATURES_NOTIFICATIONS=//p' <<<"$env" | tail -n 1)"
  if [ "$mode" = rollback ] && ! grep -q '^LOFT_FEATURES_NOTIFICATIONS=' <<<"$env"; then
    echo "deploy: rollback: LOFT_FEATURES_NOTIFICATIONS absent in pre-M20 server env; skipping only notifications flag check"
  elif [ "$(flag_state "$notifications")" != on ]; then
    echo "deploy: the running server has LOFT_FEATURES_NOTIFICATIONS=${notifications:-unset} (notifications off) while the web image has it on" >&2
    status=2
  fi
  return "$status"
}
