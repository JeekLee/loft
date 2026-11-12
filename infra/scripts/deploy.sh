#!/usr/bin/env bash
# Deploy main to production (https://loft.jeeklee.com) on the OCI VM `prod-app-01`. ADR-0008, M7.
#   corepack pnpm run deploy                    deploy main (from the main checkout, on a clean `main`)
#   bash infra/scripts/deploy.sh --rollback SHA  run an earlier deployed tag again (no build, no ship)
#   bash infra/scripts/deploy.sh --status        read-only: configured/running tags, markers, rollback tags, last
#                                                backup, LiveKit certificate expiry
#
# Deploy: checks the checkout and infra/.env.prod -> git pull --ff-only -> builds loft-server:<sha> and
# loft-web:<sha> here (aarch64, same as the VM) -> ships them with `docker save | zstd | ssh … docker load` ->
# copies the compose file, cloudflared config, backup scripts, systemd units, tunnel credentials and a VM-side
# .env.prod to /opt/loft -> `docker compose -p loft up -d --no-build` on the VM -> waits for the server (and LiveKit
# + Caddy when the livekit marker is set; a changed livekit.yaml/caddy.yaml recreates its container) ->
# smoke tests through an ssh port-forward -> prints commit, images and ps -> prunes old image tags (keeps 3).
#
# Profiles come only from markers on the VM (Rulings R2, R10): `tunnel` (cloudflared) only with
# /opt/loft/state/tunnel-armed, `livekit` only with /opt/loft/state/livekit-enabled. Services of a profile whose
# marker is absent are stopped and removed. Two live connectors in front of two databases would split writes, so
# this script never creates tunnel-armed; the cutover runbook does. COMPOSE_* keys are refused in the env file and
# COMPOSE_PROFILES is cleared for every remote compose, so nothing else can turn a profile on.
#
# Rollback (Ruling R9): SHA must be listed in /opt/loft/state/deployed-tags (the last 3 deployed SHAs). It only
# changes LOFT_IMAGE_TAG in the VM env and runs up/health/smoke. Flyway migrations are forward-only: if a newer
# release changed the schema, the old server may not start; then restore a dump (docs/runbooks/db-backup-restore.md).
# The next normal deploy goes back to main's SHA.
#
# Environment:
#   LOFT_DEPLOY_HOST            ssh host (default prod-app-01; always an ssh alias, never an IP)
#   LOFT_DEPLOY_ENV_FILE        local env file (default infra/.env.prod)
#   LOFT_DEPLOY_ALLOW_WORKTREE  =1 for testing the pipeline from a worktree branch before the cutover: skips only
#                               the main-checkout/branch checks and `git pull`; all env and secret checks still run,
#                               and it refuses once the VM's tunnel is armed.
set -euo pipefail

die() {
  echo "deploy: $*" >&2
  exit 1
}
note() { echo "deploy: $*"; }

host="${LOFT_DEPLOY_HOST:-prod-app-01}"
remote_dir=/opt/loft
keep_tags=3
# Optional profiles and their markers in $remote_dir/state.
declare -A profile_marker=([tunnel]=tunnel-armed [livekit]=livekit-enabled)

mode=deploy rollback_tag=""
case "${1:-}" in
  "") ;;
  --rollback) mode=rollback; rollback_tag="${2:-}"; [ -n "$rollback_tag" ] || die "--rollback needs a SHA" ;;
  --status) mode=status ;;
  -h | --help) sed -n '2,31p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
  *) die "unknown argument: $1 (see --help)" ;;
esac

root="$(git rev-parse --show-toplevel)" || die "not inside a git repository"
cd "$root"
# shellcheck source=SCRIPTDIR/lib/server-flags.sh
. infra/scripts/lib/server-flags.sh
# shellcheck source=SCRIPTDIR/lib/playback-smoke.sh
. infra/scripts/lib/playback-smoke.sh

ssh_opts=(-o BatchMode=yes -o ConnectTimeout=15 -o ServerAliveInterval=15)
# Remote commands are built here on purpose (paths and the tag are expanded locally).
# shellcheck disable=SC2029
remote() { ssh "${ssh_opts[@]}" "$host" "$@"; }
# Every remote compose runs without COMPOSE_PROFILES: profiles come only from markers.
compose="env -u COMPOSE_PROFILES docker compose -p loft -f $remote_dir/compose.prod.yml --env-file $remote_dir/.env.prod"

archive="" forward_pid=""
# shellcheck disable=SC2317 # called from the EXIT trap
cleanup() {
  [ -z "$archive" ] || rm -f "$archive"
  [ -z "$forward_pid" ] || kill "$forward_pid" 2>/dev/null || true
}
trap cleanup EXIT

# Sets REPLY to 1 (marker present) or 0 (absent). Anything but test's 0/1 (ssh failure: 255) stops the deploy,
# so a dropped connection never reads as "not armed" and takes the live tunnel down.
marker() {
  local rc=0
  remote "test -e $remote_dir/state/$1" || rc=$?
  case "$rc" in
    0) REPLY=1 ;;
    1) REPLY=0 ;;
    *) die "cannot check $remote_dir/state/$1 on $host (exit $rc); stopping before compose" ;;
  esac
}

# Fills `profiles` (compose args), `absent_profiles` and `armed` from the markers.
read_markers() {
  profiles=() absent_profiles=() armed=0
  local p
  for p in "${!profile_marker[@]}"; do
    marker "${profile_marker[$p]}"
    if [ "$REPLY" = 1 ]; then profiles+=(--profile "$p"); else absent_profiles+=("$p"); fi
    [ "$p" != tunnel ] || armed="$REPLY"
  done
}

refuse_compose_keys_on_vm() {
  local keys
  keys="$(remote "grep -oE '^[[:space:]]*(export[[:space:]]+)?COMPOSE_[A-Z0-9_]*' $remote_dir/.env.prod || true" | sort -u | tr '\n' ' ')"
  [ -z "$keys" ] || die "$host:$remote_dir/.env.prod sets $keys; profiles must come only from markers"
}

tunnel_banner() {
  echo "deploy: ==========================================================================" >&2
  echo "deploy: TUNNEL NOT ARMED: cloudflared was NOT started on $host." >&2
  echo "deploy: $remote_dir/state/tunnel-armed does not exist, so https://loft.jeeklee.com is not served" >&2
  echo "deploy: from this stack (Ruling R2: never two connectors in front of two databases). Only the" >&2
  echo "deploy: cutover runbook creates that marker. Public smoke checks are skipped." >&2
  echo "deploy: ==========================================================================" >&2
}

# Stops services of the profiles whose marker is absent (R10), then up -d with the marker profiles. The stop runs
# first so a failed `up` cannot skip it, and every remote answer is checked: an ssh or compose failure stops the
# deploy instead of reading as "nothing to stop" (fail closed, the stop half of R2).
up_stack() {
  local p base all only svc ids
  base="$(remote "$compose config --services")" || die "cannot list compose services on $host; stopping before up"
  base="$(sort <<<"$base")"
  for p in "${absent_profiles[@]}"; do
    all="$(remote "$compose --profile $p config --services")" \
      || die "cannot list services of profile '$p' on $host; stopping before up"
    only="$(comm -13 <(echo "$base") <(sort <<<"$all"))"
    for svc in $only; do
      ids="$(remote "$compose --profile $p ps -q $svc")" \
        || die "cannot check whether $svc runs on $host (profile '$p' has no marker); stopping before up"
      if [ -n "$ids" ]; then
        remote "$compose --profile $p rm -sf $svc" \
          || die "cannot stop $svc on $host although profile '$p' has no marker ($remote_dir/state/${profile_marker[$p]})"
        note "stopped $svc: profile '$p' has no marker ($remote_dir/state/${profile_marker[$p]})"
      fi
    done
  done
  note "starting on $host: docker compose -p loft ${profiles[*]} up -d --no-build"
  remote "$compose ${profiles[*]} up -d --no-build --remove-orphans" \
    || die "compose up failed on $host (see above); markers: ${profiles[*]:-none} (absent: ${absent_profiles[*]:-none})"
  [ "$armed" = 1 ] || tunnel_banner
}

# wait_healthy SERVICE [TRIES]: polls the container's health every 5s (default 60 tries = 5 minutes).
wait_healthy() {
  local svc="$1" tries="${2:-60}" id status=starting
  note "waiting for $svc health..."
  id="$(remote "$compose ${profiles[*]} ps -q $svc")"
  [ -n "$id" ] || die "$svc container not found on $host"
  for _ in $(seq 1 "$tries"); do
    status="$(remote docker inspect -f '{{.State.Health.Status}}' "$id")"
    case "$status" in
      healthy) break ;;
      unhealthy) remote "$compose ${profiles[*]} logs --tail 100 $svc" >&2; die "$svc is unhealthy" ;;
    esac
    sleep 5
  done
  [ "$status" = "healthy" ] \
    || { remote "$compose ${profiles[*]} logs --tail 100 $svc" >&2; die "$svc not healthy after $((tries * 5))s"; }
  note "$svc healthy"
}

# Server always; LiveKit and Caddy too when the livekit marker turned their profile on.
wait_stack_healthy() {
  wait_healthy server
  if [[ " ${profiles[*]} " == *" livekit "* ]]; then
    wait_healthy livekit 24
    wait_healthy caddy 24
  fi
}

# Prints the running server's feature flags (compose always passes them; application.yml binds the same names). The
# smoke cannot see them without a session (the security chain answers before routing). Reading them is cosmetic: a
# failure is only a warning (re-review N1). Studios, voice, playback, perform, bag library, friends, studio playlist, studio designs, studio notices or notifications resolving off fails the deploy
# R35: rollback permits only absent perform/bag/friends/playlist/designs/notices/notifications entries on pre-M6/pre-M14/pre-M16/pre-M17/pre-M18/pre-M19/pre-M20 targets; all other flag checks still apply.
# (the shipped web image has all ten on; the env file was already checked before shipping, so this only catches a VM
# that differs). Tested: infra/scripts/test/server-flags.test.sh.
server_flags() {
  local id status=0
  id="$(remote "$compose ${profiles[*]} ps -q server" 2>/dev/null)" || id=""
  server_flags_report "$host" "$id" "$mode" || status=$?
  [ "$status" != 2 ] || die "a feature is off on the server; LOFT_FEATURES_STUDIOS, LOFT_FEATURES_VOICE, LOFT_FEATURES_PLAYBACK, LOFT_FEATURES_PERFORM, LOFT_FEATURES_BAG_LIBRARY, LOFT_FEATURES_FRIENDS, LOFT_FEATURES_STUDIO_PLAYLIST, LOFT_FEATURES_STUDIO_DESIGNS, LOFT_FEATURES_STUDIO_NOTICES and LOFT_FEATURES_NOTIFICATIONS must be true in the container (check $remote_dir/.env.prod)"
}

# smoke.sh through an ssh port-forward to the VM's 127.0.0.1:8088, the web image check, and the public smoke
# when the tunnel is armed.
smoke() {
  local tag="$1" what="$2" port ws_origin storage_port server_id server_ip
  # Nginx exposes only /actuator/health. Forward the private container IP separately for the storage group,
  # keeping health group routes off the public reverse proxy and out of the compose liveness check.
  server_id="$(remote "$compose ${profiles[*]} ps -q server")" || die "cannot find server for storage smoke"
  [[ "$server_id" =~ ^[0-9a-f]+$ ]] || die "invalid server id for storage smoke"
  server_ip="$(remote "docker inspect --format '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}' $server_id")" || die "cannot find server IP for storage smoke"
  [[ "$server_ip" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "invalid server IP for storage smoke"
  storage_port="$(python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])')"
  port="$(python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])')"
  ssh "${ssh_opts[@]}" -N -o ExitOnForwardFailure=yes -L "127.0.0.1:$port:127.0.0.1:8088" -L "127.0.0.1:$storage_port:$server_ip:8080" "$host" &
  forward_pid=$!
  for _ in $(seq 1 30); do
    curl -s -o /dev/null --max-time 2 "http://127.0.0.1:$port/" && break
    sleep 1
  done
  note "smoke test via ssh forward 127.0.0.1:$port -> $host:127.0.0.1:8088..."
  ws_origin="$(remote "sed -n 's/^LOFT_WS_ALLOWED_ORIGINS=//p' $remote_dir/.env.prod" | tail -n 1 | cut -d, -f1)"
  bash infra/scripts/smoke.sh "http://127.0.0.1:$port" "${ws_origin:-https://loft.jeeklee.com}" "$mode" \
    || die "smoke test failed ($what is running on $host; check it or roll back)"
  # Normal deploy always requires storage proof. R45 permits only a missing group on an older rollback image.
  storage_smoke "http://127.0.0.1:$storage_port" "$mode" || die "storage smoke failed ($what is running on $host)"
  hall_playlist_smoke "$compose ${profiles[*]}" || die "hall playlist smoke failed ($what is running on $host)"
  kill "$forward_pid" 2>/dev/null || true
  forward_pid=""
  # The smoke cannot open /ws without a session; prove the deployed web image (the same image, built here) still
  # proxies the WebSocket upgrade and the forwarding headers against a throwaway upstream.
  if docker image inspect "loft-web:$tag" >/dev/null 2>&1; then
    bash infra/scripts/check-forwarded-headers.sh "loft-web:$tag" \
      || die "web image check failed ($what is running on $host; check it or roll back)"
  else
    note "loft-web:$tag is not on this host; check-forwarded-headers skipped (it ran when $tag was deployed)"
  fi
  if [ "$armed" = 1 ]; then
    note "public smoke test..."
    bash infra/scripts/smoke.sh https://loft.jeeklee.com https://loft.jeeklee.com "$mode" \
      || die "public smoke test failed ($what is running on $host; check it or roll back)"
  fi
}

report() {
  remote "$compose ${profiles[*]} images"
  remote "$compose ${profiles[*]} ps"
}

# ---------------------------------------------------------------------------------------------------------------
if [ "$mode" = status ]; then
  remote bash -s <<EOF
set -uo pipefail
echo "== $host:$remote_dir"
# configured = what the VM env names (a failed rollback leaves its target here); running = the images the server
# and web containers were actually created from.
echo "configured tag: \$(sed -n 's/^LOFT_IMAGE_TAG=//p' $remote_dir/.env.prod 2>/dev/null | tail -n 1)"
running=""
for svc in server web; do
  id="\$($compose ps -q \$svc 2>/dev/null | head -n 1)"
  img="\$( [ -z "\$id" ] || docker inspect -f '{{.Config.Image}}' "\$id" 2>/dev/null)"
  running="\$running \$svc=\${img:-none}"
done
echo "running:\$running"
tags=""
for t in \$(tail -n $keep_tags $remote_dir/state/deployed-tags 2>/dev/null); do
  docker image inspect "loft-server:\$t" "loft-web:\$t" >/dev/null 2>&1 && tags="\$tags \$t"
done
echo "rollback tags (oldest first, images present):\${tags:- none}"
for m in tunnel-armed livekit-enabled; do
  if [ -e $remote_dir/state/\$m ]; then echo "marker \$m: SET"; else echo "marker \$m: absent"; fi
done
echo "== containers (project loft)"
docker ps -a --filter label=com.docker.compose.project=loft --format '{{.Names}}  {{.Image}}  {{.Status}}'
echo "== backup"
systemctl list-timers loft-db-backup.timer --no-pager | head -n 2
systemctl show loft-db-backup.service -p Result -p ExecMainStatus -p ExecMainExitTimestamp --no-pager
journalctl -u loft-db-backup.service -n 50 -o short-iso --no-pager | grep -E 'backup-db:|Failed' | tail -n 3
echo "newest objects in loft-backups-prod:"
docker run --rm ghcr.io/oracle/oci-cli:20261021@sha256:36e59064541e0caefc5ede31f487868e103a2937a03f49aa6bc2b114ac29074c \
  os object list --auth instance_principal --region ap-chuncheon-1 --namespace ax4yxkqaarae \
  --bucket-name loft-backups-prod --prefix postgres/loft- --all --fields name,size \
  --query 'data[].[name, size]' --output table 2>&1 | tail -n 5
EOF
  # LiveKit certificates (Caddy renews them through ACME HTTP-01 on :80, which must stay open). Checked from this
  # host through public DNS, like a client.
  echo "== LiveKit TLS certificates"
  for name in lk.loft.jeeklee.com turn.loft.jeeklee.com; do
    end="$(timeout 15 openssl s_client -connect "$name:443" -servername "$name" </dev/null 2>/dev/null \
      | openssl x509 -noout -enddate 2>/dev/null | sed 's/^notAfter=//')" || true
    echo "$name notAfter: ${end:-unknown (no certificate read)}"
  done
  exit 0
fi

if [ "$mode" = rollback ]; then
  [[ "$rollback_tag" =~ ^[0-9a-f]{7,40}$ ]] || die "not a commit SHA: $rollback_tag"
  tags="$(remote "cat $remote_dir/state/deployed-tags")" || die "cannot read $host:$remote_dir/state/deployed-tags"
  grep -qx "$rollback_tag" <<<"$tags" \
    || die "$rollback_tag is not a deployed tag on $host (deployed-tags: $(echo "$tags" | tr '\n' ' '))"
  for image in "loft-server:$rollback_tag" "loft-web:$rollback_tag"; do
    remote docker image inspect "$image" >/dev/null 2>&1 || die "$image is not on $host"
  done
  refuse_compose_keys_on_vm
  read_markers
  current="$(remote "sed -n 's/^LOFT_IMAGE_TAG=//p' $remote_dir/.env.prod" | tail -n 1)"
  note "ROLLBACK on $host: $current -> $rollback_tag (no build, no ship). Flyway is forward-only: if $current" \
    "migrated the schema, $rollback_tag may not start; then restore a dump (docs/runbooks/db-backup-restore.md)."
  # Only LOFT_IMAGE_TAG changes; values are never printed.
  remote "set -e; umask 077; f=$remote_dir/.env.prod; { grep -v '^LOFT_IMAGE_TAG=' \$f; echo LOFT_IMAGE_TAG=$rollback_tag; } >\$f.tmp && chmod 0600 \$f.tmp && mv -f \$f.tmp \$f"
  up_stack
  wait_stack_healthy
  server_flags
  smoke "$rollback_tag" "rolled-back $rollback_tag"
  report
  note "rolled back to $rollback_tag. The next normal deploy runs main's SHA again."
  exit 0
fi

# --- deploy ---------------------------------------------------------------------------------------------------
testing=0
[ "${LOFT_DEPLOY_ALLOW_WORKTREE:-0}" = 1 ] && testing=1
if [ "$testing" = 1 ]; then
  echo "deploy: ########################################################################" >&2
  echo "deploy: # TESTING MODE (LOFT_DEPLOY_ALLOW_WORKTREE=1): deploying $(git rev-parse --abbrev-ref HEAD)" >&2
  echo "deploy: # from $root without the main-checkout/branch checks and without git pull." >&2
  echo "deploy: ########################################################################" >&2
else
  # The main checkout has .git as a directory; linked worktrees have a .git file.
  [ "$(git rev-parse --git-dir)" = "$(git rev-parse --git-common-dir)" ] \
    || die "run from the main checkout, not a worktree"
  branch="$(git rev-parse --abbrev-ref HEAD)"
  [ "$branch" = "main" ] || die "on '$branch'; switch to main first"
fi

[ -z "$(git status --porcelain)" ] || die "working tree is dirty; commit or clean it first"

env_file="${LOFT_DEPLOY_ENV_FILE:-infra/.env.prod}"
[ -f "$env_file" ] || die "$env_file not found: cp infra/.env.prod.example infra/.env.prod and fill it in"
env_value() { sed -n "s/^$1=//p" "$env_file" | tail -n 1; }

# Compose reads COMPOSE_* (e.g. COMPOSE_PROFILES=tunnel) from --env-file; that would bypass the markers (R2).
compose_keys="$(grep -oE '^[[:space:]]*(export[[:space:]]+)?COMPOSE_[A-Z0-9_]*' "$env_file" | sort -u | tr '\n' ' ' || true)"
[ -z "$compose_keys" ] || die "$env_file sets $compose_keys; remove them (profiles come only from the VM markers)"

for key in LOFT_DB_USER LOFT_DB_PASSWORD LOFT_WS_ALLOWED_ORIGINS; do
  [ -n "$(env_value "$key")" ] || die "$key is not set in $env_file"
done
creds="$(env_value LOFT_CLOUDFLARED_CREDENTIALS)"
[ -n "$creds" ] || die "LOFT_CLOUDFLARED_CREDENTIALS is not set in $env_file (local path of the tunnel credentials)"
[ -r "$creds" ] || die "tunnel credentials file is missing or unreadable: $creds"

# Google login is required in production (ADR-0009): the server does not start without the client. Check
# presence only; never print the values.
for key in LOFT_GOOGLE_CLIENT_ID LOFT_GOOGLE_CLIENT_SECRET; do
  [ -n "$(env_value "$key")" ] || die "$key is not set in $env_file (Google OAuth client; see infra/.env.prod.example)"
done
# M3 voice (Ruling R17, on since M3 shipped, R24). The LiveKit pair is required: the flag comes from compose.prod.yml's
# default (true), not from this file, and a server with voice on refuses to start without it. Prod has both keys since M7 (the
# `livekit` service uses them too). Names only, never values.
for key in LIVEKIT_API_KEY LIVEKIT_API_SECRET; do
  [ -n "$(env_value "$key")" ] || die "$key is not set in $env_file (LiveKit key pair; the server needs it once voice is on)"
done
# M4 studios, M3 voice, M5 playback, M6 perform, M14 bag library, M16 friends, M17 studio playlist, M18 studio designs, M19 studio notices and M20 notifications: on by default (compose.prod.yml) and in the web image (apps/web/Dockerfile ARG/ENV,
# build-time). A false here would ship a server with the feature off behind a web build that shows it (voice: a mic
# button whose token request 404s), so it is refused before anything is built or shipped. Anything but true/false
# (any case, optionally quoted, as compose strips quotes) is refused too: Spring turns a flag on only for `true`.
for key in LOFT_FEATURES_STUDIOS LOFT_FEATURES_VOICE LOFT_FEATURES_PLAYBACK LOFT_FEATURES_PERFORM LOFT_FEATURES_BAG_LIBRARY LOFT_FEATURES_FRIENDS LOFT_FEATURES_STUDIO_PLAYLIST LOFT_FEATURES_STUDIO_DESIGNS LOFT_FEATURES_STUDIO_NOTICES LOFT_FEATURES_NOTIFICATIONS; do
  # M18/M19/M20: distinguish an absent override from a present empty value, including quoted empties.
  if { [ "$key" = LOFT_FEATURES_STUDIO_DESIGNS ] || [ "$key" = LOFT_FEATURES_STUDIO_NOTICES ] || [ "$key" = LOFT_FEATURES_NOTIFICATIONS ]; } && grep -q "^$key=" "$env_file"; then
    [ "$(flag_state "$(env_value "$key")")" = on ] || die "$key in $env_file must be true (explicit empty/off/invalid overrides are refused)"
  fi
  [ "$(env_flag_state "$(env_value "$key")")" = on ] \
    || die "$key in $env_file must be true or unset (the web image has it on at build time; turning it off needs a code change: apps/web/Dockerfile and compose.prod.yml)"
done
# M5 playback and uploads (Ruling R16): same rule as voice. Uploads must go to the OCI bucket in production: `local`
# would keep them in the server container's tmp dir (lost on every deploy), so only `oci` or unset (compose default oci).
storage_kind="$(env_value LOFT_STORAGE_KIND | sed -e 's/^"\(.*\)"$/\1/' -e "s/^'\(.*\)'$/\1/")"
case "$storage_kind" in
  "" | oci) ;;
  *) die "LOFT_STORAGE_KIND in $env_file must be oci or unset (production uploads live in the OCI bucket)" ;;
esac
# The read URLs' origin is built from the namespace and region, and the web CSP names exactly that origin
# (apps/web/nginx/security-headers.conf): another value would ship media the browser refuses to play.
for pair in LOFT_STORAGE_OCI_NAMESPACE=ax4yxkqaarae LOFT_STORAGE_OCI_REGION=ap-chuncheon-1; do
  value="$(env_value "${pair%%=*}")"
  [ -z "$value" ] || [ "$value" = "${pair#*=}" ] \
    || die "${pair%%=*} in $env_file must be unset or ${pair#*=} (the web CSP names that media origin)"
done
# Values copied unchanged from .env.prod.example (`change-me…`) pass the presence checks and even start the
# server, but Google login is then broken. Report only the key names.
placeholders="$(grep -E '^[A-Z0-9_]+=.*change-me' "$env_file" | cut -d= -f1 | sort -u | tr '\n' ' ' || true)"
[ -z "$placeholders" ] || die "still example placeholders (change-me) in $env_file: $placeholders"
[ -n "$(env_value LOFT_ADMIN_BOOTSTRAP_EMAIL)" ] \
  || echo "deploy: note: LOFT_ADMIN_BOOTSTRAP_EMAIL is empty, so no account becomes ADMIN" >&2

[ "$(uname -m)" = aarch64 ] || die "this host is $(uname -m); images must be built on aarch64 (the VM's arch)"
command -v zstd >/dev/null || die "zstd is not installed here"

remote_arch="$(remote uname -m)" || die "cannot ssh to $host"
[ "$remote_arch" = aarch64 ] || die "$host is $remote_arch, not aarch64"

if [ "$testing" = 1 ]; then
  marker tunnel-armed
  [ "$REPLY" = 0 ] || die "testing mode refused: $host:$remote_dir/state/tunnel-armed exists (the VM is public prod)"
elif [ "${LOFT_DEPLOY_REEXEC:-0}" != 1 ]; then
  before_pull="$(git rev-parse HEAD)"
  git pull --ff-only
  if [ "$(git rev-parse HEAD)" != "$before_pull" ]; then
    # Bash has already loaded functions from the old checkout. Restart to load the pulled code and helpers;
    # the inherited marker skips a second pull so this invocation can re-exec at most once.
    note "HEAD changed after pull; restarting the updated deploy script..."
    export LOFT_DEPLOY_REEXEC=1
    exec bash "$root/infra/scripts/deploy.sh" "$@"
  fi
fi

commit="$(git rev-parse --short HEAD)"
export LOFT_IMAGE_TAG="$commit"
images=("loft-server:$commit" "loft-web:$commit")

# --- Build here (never on the shared VM) ---
note "building ${images[*]}..."
env -u COMPOSE_PROFILES docker compose -p loft-build -f infra/compose.prod.yml --env-file "$env_file" build server web

# --- Prepare /opt/loft on the VM ---
remote_uid="$(remote id -u)"
remote_gid="$(remote id -g)"
remote bash -s <<EOF
set -euo pipefail
if ! command -v zstd >/dev/null; then
  echo "deploy: zstd is missing on \$(hostname); installing it (apt-get install zstd)"
  sudo apt-get update -qq && sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -qq zstd
fi
[ -d $remote_dir ] || sudo install -d -o $remote_uid -g $remote_gid -m 0755 $remote_dir
install -d -m 0755 $remote_dir/state $remote_dir/cloudflared $remote_dir/scripts $remote_dir/systemd
install -d -m 0700 $remote_dir/secrets $remote_dir/backups
EOF

# --- Ship images (skip a tag the VM already has) ---
for image in "${images[@]}"; do
  if remote docker image inspect "$image" >/dev/null 2>&1; then
    note "$image already on $host, not shipping"
    continue
  fi
  archive="$(mktemp --suffix .tar.zst)" # also removed by the EXIT trap
  start=$SECONDS
  docker save "$image" | zstd -q -T0 -3 -f -o "$archive"
  remote 'zstd -q -d | docker load -q' <"$archive" >/dev/null || die "shipping $image failed"
  note "shipped $image: $(numfmt --to=iec "$(docker image inspect -f '{{.Size}}' "$image")") image," \
    "$(numfmt --to=iec "$(stat -c %s "$archive")") zstd over ssh, $((SECONDS - start))s"
  rm -f "$archive"
  archive=""
  remote docker image inspect "$image" >/dev/null || die "$image did not arrive on $host"
done

# --- Ship config, scripts and units (the compose file is the same file as in the repo, not a fork) ---
tar -C infra -cf - compose.prod.yml cloudflared/loft.yml scripts/backup-db.sh scripts/restore-db.sh \
  systemd/loft-db-backup.service systemd/loft-db-backup.timer livekit/livekit.yaml livekit/caddy.yaml \
  | remote "tar -C $remote_dir --no-same-owner -xf -"

# Tunnel credentials: 0400, owned by the uid cloudflared runs as. Copied only when they changed.
if [ "$(sha256sum <"$creds" | cut -d' ' -f1)" != \
  "$(remote "sha256sum $remote_dir/secrets/cloudflared-loft.json 2>/dev/null | cut -d' ' -f1" || true)" ]; then
  remote "umask 077; f=$remote_dir/secrets/cloudflared-loft.json; cat >\$f.tmp && chmod 0400 \$f.tmp && mv -f \$f.tmp \$f" <"$creds"
  note "tunnel credentials copied to $host:$remote_dir/secrets/ (0400)"
fi

# VM-side env: the local values with the VM's credentials path, cloudflared uid, the image tag and the LiveKit/Caddy
# config hashes (compose labels: a changed config file recreates its container). Values are never printed.
{
  grep -vE '^(LOFT_CLOUDFLARED_CREDENTIALS|LOFT_CLOUDFLARED_UID|LOFT_CLOUDFLARED_GID|LOFT_IMAGE_TAG|LOFT_(LIVEKIT|CADDY)_CONFIG_SHA)=' "$env_file"
  echo "# Written by infra/scripts/deploy.sh; edit infra/.env.prod in the main checkout instead."
  echo "LOFT_CLOUDFLARED_CREDENTIALS=$remote_dir/secrets/cloudflared-loft.json"
  echo "LOFT_CLOUDFLARED_UID=$remote_uid"
  echo "LOFT_CLOUDFLARED_GID=$remote_gid"
  echo "LOFT_IMAGE_TAG=$commit"
  echo "LOFT_LIVEKIT_CONFIG_SHA=$(sha256sum <infra/livekit/livekit.yaml | cut -c1-16)"
  echo "LOFT_CADDY_CONFIG_SHA=$(sha256sum <infra/livekit/caddy.yaml | cut -c1-16)"
} | remote "umask 077; f=$remote_dir/.env.prod; cat >\$f.tmp && chmod 0600 \$f.tmp && mv -f \$f.tmp \$f"

# --- Daily DB backup timer (idempotent) ---
remote bash -s <<EOF
set -euo pipefail
changed=0
for unit in loft-db-backup.service loft-db-backup.timer; do
  if ! cmp -s $remote_dir/systemd/\$unit /etc/systemd/system/\$unit; then
    sudo install -m 0644 $remote_dir/systemd/\$unit /etc/systemd/system/\$unit
    changed=1
  fi
done
[ \$changed = 0 ] || { sudo systemctl daemon-reload; echo "deploy: backup units installed/updated"; }
sudo systemctl enable --now loft-db-backup.timer >/dev/null
EOF

# --- Up, health, smoke ---
read_markers
up_stack
wait_stack_healthy
server_flags
smoke "$commit" "the new version"

# --- Report ---
note "commit $commit ($(git log -1 --format=%s))"
report

# --- Keep the last $keep_tags deployed SHAs for rollback; prune older loft-server/loft-web tags only ---
remote bash -s <<EOF
set -euo pipefail
history=$remote_dir/state/deployed-tags
{ grep -vx "$commit" "\$history" 2>/dev/null || true; echo "$commit"; } | tail -n $keep_tags >"\$history.tmp" \\
  && mv -f "\$history.tmp" "\$history"
keep="\$(tail -n $keep_tags "\$history")"
for ref in \$(docker image ls --format '{{.Repository}}:{{.Tag}}' | grep -E '^loft-(server|web):' || true); do
  grep -qx "\${ref#*:}" <<<"\$keep" && continue
  docker image rm "\$ref" >/dev/null 2>&1 && echo "deploy: pruned \$ref" || echo "deploy: kept \$ref (in use)"
done
echo "deploy: rollback tags kept on \$(hostname): \$(echo \$keep)"
EOF

if [ "$armed" = 1 ]; then
  note "done -> https://loft.jeeklee.com"
else
  note "done on $host (tunnel not armed: not public)"
fi
