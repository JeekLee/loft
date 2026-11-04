#!/usr/bin/env bash
# Deploy main to production (https://loft.jeeklee.com) on the OCI VM `prod-app-01`. ADR-0008, M7.
# Run from the main checkout (not a worktree), on a clean `main`:
#   corepack pnpm run deploy        (or: bash infra/scripts/deploy.sh)
#
# What it does: checks the checkout and infra/.env.prod -> git pull --ff-only -> builds loft-server:<sha> and
# loft-web:<sha> here (aarch64, same as the VM) -> ships them with `docker save | zstd | ssh … docker load` ->
# copies the compose file, cloudflared config, backup scripts, systemd units, tunnel credentials and a VM-side
# .env.prod to /opt/loft -> `docker compose -p loft up -d --no-build` on the VM -> waits for the server ->
# smoke tests through an ssh port-forward -> prints commit, images and ps -> prunes old image tags (keeps 3).
#
# The cloudflared connector (`tunnel` profile) starts only when the VM has /opt/loft/state/tunnel-armed
# (Ruling R2): two live connectors in front of two databases would split writes. This script never creates
# that marker; the cutover runbook does. /opt/loft/state/livekit-enabled likewise adds `--profile livekit`.
#
# Environment:
#   LOFT_DEPLOY_HOST            ssh host (default prod-app-01; always an ssh alias, never an IP)
#   LOFT_DEPLOY_ENV_FILE        local env file (default infra/.env.prod)
#   LOFT_DEPLOY_ALLOW_WORKTREE  =1 for testing the pipeline from a worktree branch: skips only the
#                               main-checkout/branch checks and `git pull`. All env and secret checks still run.
set -euo pipefail

die() {
  echo "deploy: $*" >&2
  exit 1
}
note() { echo "deploy: $*"; }

host="${LOFT_DEPLOY_HOST:-prod-app-01}"
remote_dir=/opt/loft
keep_tags=3

root="$(git rev-parse --show-toplevel)" || die "not inside a git repository"
cd "$root"

if [ "${LOFT_DEPLOY_ALLOW_WORKTREE:-0}" = 1 ]; then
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
# Values copied unchanged from .env.prod.example (`change-me…`) pass the presence checks and even start the
# server, but Google login is then broken. Report only the key names.
placeholders="$(grep -E '^[A-Z0-9_]+=.*change-me' "$env_file" | cut -d= -f1 | sort -u | tr '\n' ' ' || true)"
[ -z "$placeholders" ] || die "still example placeholders (change-me) in $env_file: $placeholders"
[ -n "$(env_value LOFT_ADMIN_BOOTSTRAP_EMAIL)" ] \
  || echo "deploy: note: LOFT_ADMIN_BOOTSTRAP_EMAIL is empty, so no account becomes ADMIN" >&2

[ "$(uname -m)" = aarch64 ] || die "this host is $(uname -m); images must be built on aarch64 (the VM's arch)"
command -v zstd >/dev/null || die "zstd is not installed here"

ssh_opts=(-o BatchMode=yes -o ConnectTimeout=15 -o ServerAliveInterval=15)
# Remote commands are built here on purpose (paths and the tag are expanded locally).
# shellcheck disable=SC2029
remote() { ssh "${ssh_opts[@]}" "$host" "$@"; }

remote_arch="$(remote uname -m)" || die "cannot ssh to $host"
[ "$remote_arch" = aarch64 ] || die "$host is $remote_arch, not aarch64"

if [ "${LOFT_DEPLOY_ALLOW_WORKTREE:-0}" != 1 ]; then
  git pull --ff-only
fi

commit="$(git rev-parse --short HEAD)"
export LOFT_IMAGE_TAG="$commit"
images=("loft-server:$commit" "loft-web:$commit")

# --- Build here (never on the shared VM) ---
note "building ${images[*]}..."
docker compose -p loft-build -f infra/compose.prod.yml --env-file "$env_file" build server web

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
  archive="$(mktemp --suffix .tar.zst)"
  start=$SECONDS
  docker save "$image" | zstd -q -T0 -3 -f -o "$archive"
  remote 'zstd -q -d | docker load -q' <"$archive" >/dev/null || { rm -f "$archive"; die "shipping $image failed"; }
  note "shipped $image: $(numfmt --to=iec "$(docker image inspect -f '{{.Size}}' "$image")") image," \
    "$(numfmt --to=iec "$(stat -c %s "$archive")") zstd over ssh, $((SECONDS - start))s"
  rm -f "$archive"
  remote docker image inspect "$image" >/dev/null || die "$image did not arrive on $host"
done

# --- Ship config, scripts and units (the compose file is the same file as in the repo, not a fork) ---
tar -C infra -cf - compose.prod.yml cloudflared/loft.yml scripts/backup-db.sh scripts/restore-db.sh \
  systemd/loft-db-backup.service systemd/loft-db-backup.timer \
  | remote "tar -C $remote_dir --no-same-owner -xf -"

# Tunnel credentials: 0400, owned by the uid cloudflared runs as. Copied only when they changed.
if [ "$(sha256sum <"$creds" | cut -d' ' -f1)" != \
  "$(remote "sha256sum <$remote_dir/secrets/cloudflared-loft.json 2>/dev/null | cut -d' ' -f1" || true)" ]; then
  remote "umask 077; f=$remote_dir/secrets/cloudflared-loft.json; cat >\$f.tmp && chmod 0400 \$f.tmp && mv -f \$f.tmp \$f" <"$creds"
  note "tunnel credentials copied to $host:$remote_dir/secrets/ (0400)"
fi

# VM-side env: the local values with the VM's credentials path, cloudflared uid and the image tag. Values are
# never printed.
{
  grep -vE '^(LOFT_CLOUDFLARED_CREDENTIALS|LOFT_CLOUDFLARED_UID|LOFT_CLOUDFLARED_GID|LOFT_IMAGE_TAG)=' "$env_file"
  echo "# Written by infra/scripts/deploy.sh; edit infra/.env.prod in the main checkout instead."
  echo "LOFT_CLOUDFLARED_CREDENTIALS=$remote_dir/secrets/cloudflared-loft.json"
  echo "LOFT_CLOUDFLARED_UID=$remote_uid"
  echo "LOFT_CLOUDFLARED_GID=$remote_gid"
  echo "LOFT_IMAGE_TAG=$commit"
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

# --- Up ---
armed=0
remote "test -e $remote_dir/state/tunnel-armed" && armed=1
profiles=()
[ "$armed" = 1 ] && profiles+=(--profile tunnel)
remote "test -e $remote_dir/state/livekit-enabled" && profiles+=(--profile livekit)
compose="docker compose -p loft -f $remote_dir/compose.prod.yml --env-file $remote_dir/.env.prod"

note "starting on $host: $compose ${profiles[*]} up -d --no-build"
remote "$compose ${profiles[*]} up -d --no-build --pull never --remove-orphans"
if [ "$armed" != 1 ]; then
  if [ -n "$(remote "$compose --profile tunnel ps -q cloudflared")" ]; then
    remote "$compose --profile tunnel rm -sf cloudflared"
    note "stopped a cloudflared container that was running without the tunnel-armed marker"
  fi
  echo "deploy: ==========================================================================" >&2
  echo "deploy: TUNNEL NOT ARMED: cloudflared was NOT started on $host." >&2
  echo "deploy: $remote_dir/state/tunnel-armed does not exist, so https://loft.jeeklee.com is not served" >&2
  echo "deploy: from this stack (Ruling R2: never two connectors in front of two databases). Only the" >&2
  echo "deploy: cutover runbook creates that marker. Public smoke checks are skipped." >&2
  echo "deploy: ==========================================================================" >&2
fi

note "waiting for server health..."
server_id="$(remote "$compose ps -q server")"
[ -n "$server_id" ] || die "server container not found on $host"
status=starting
for _ in $(seq 1 60); do
  status="$(remote docker inspect -f '{{.State.Health.Status}}' "$server_id")"
  case "$status" in
    healthy) break ;;
    unhealthy) remote "$compose logs --tail 100 server" >&2; die "server is unhealthy" ;;
  esac
  sleep 5
done
[ "$status" = "healthy" ] || { remote "$compose logs --tail 100 server" >&2; die "server not healthy after 5 minutes"; }
note "server healthy"

# --- Smoke through an ssh port-forward to the VM's 127.0.0.1:8088 ---
port="$(python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])')"
ssh "${ssh_opts[@]}" -N -o ExitOnForwardFailure=yes -L "127.0.0.1:$port:127.0.0.1:8088" "$host" &
forward_pid=$!
trap 'kill "$forward_pid" 2>/dev/null || true' EXIT
for _ in $(seq 1 30); do
  curl -s -o /dev/null --max-time 2 "http://127.0.0.1:$port/" && break
  sleep 1
done
note "smoke test via ssh forward 127.0.0.1:$port -> $host:127.0.0.1:8088..."
ws_origin="$(env_value LOFT_WS_ALLOWED_ORIGINS | cut -d, -f1)"
bash infra/scripts/smoke.sh "http://127.0.0.1:$port" "${ws_origin:-https://loft.jeeklee.com}" \
  || die "smoke test failed (the new version is running on $host; check it or roll back)"
kill "$forward_pid" 2>/dev/null || true
trap - EXIT
# The smoke cannot open /ws without a session; prove the deployed web image (the same image, built here) still
# proxies the WebSocket upgrade and the forwarding headers against a throwaway upstream.
bash infra/scripts/check-forwarded-headers.sh "loft-web:$commit" \
  || die "web image check failed (the new version is running on $host; check it or roll back)"
if [ "$armed" = 1 ]; then
  note "public smoke test..."
  bash infra/scripts/smoke.sh https://loft.jeeklee.com \
    || die "public smoke test failed (the new version is running on $host; check it or roll back)"
fi

# --- Report ---
note "commit $commit ($(git log -1 --format=%s))"
remote "$compose ${profiles[*]} images"
remote "$compose ${profiles[*]} ps"

# --- Keep the last $keep_tags deployed SHAs for rollback; prune older loft-server/loft-web tags only ---
remote bash -s <<EOF
set -euo pipefail
history=$remote_dir/state/deployed-tags
{ grep -vx "$commit" "\$history" 2>/dev/null || true; echo "$commit"; } >"\$history.tmp" && mv -f "\$history.tmp" "\$history"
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
