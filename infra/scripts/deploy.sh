#!/usr/bin/env bash
# Deploy main to production (https://loft.jeeklee.com) on this host. ADR-0008.
# Run from the main checkout (not a worktree), on a clean `main`:
#   corepack pnpm run deploy        (or: bash infra/scripts/deploy.sh)
set -euo pipefail

die() {
  echo "deploy: $*" >&2
  exit 1
}

root="$(git rev-parse --show-toplevel)" || die "not inside a git repository"
cd "$root"

# The main checkout has .git as a directory; linked worktrees have a .git file.
[ "$(git rev-parse --git-dir)" = "$(git rev-parse --git-common-dir)" ] \
  || die "run from the main checkout, not a worktree"

branch="$(git rev-parse --abbrev-ref HEAD)"
[ "$branch" = "main" ] || die "on '$branch'; switch to main first"

[ -z "$(git status --porcelain)" ] || die "working tree is dirty; commit or clean it first"

env_file="infra/.env.prod"
[ -f "$env_file" ] || die "$env_file not found: cp infra/.env.prod.example $env_file and fill it in"

creds="$(sed -n 's/^LOFT_CLOUDFLARED_CREDENTIALS=//p' "$env_file" | tail -n 1)"
[ -n "$creds" ] || die "LOFT_CLOUDFLARED_CREDENTIALS is not set in $env_file"
[ -r "$creds" ] || die "tunnel credentials file is missing or unreadable: $creds"

# Google login is required in production (ADR-0009): the server does not start without the client. Check
# presence only; never print the values.
for key in LOFT_GOOGLE_CLIENT_ID LOFT_GOOGLE_CLIENT_SECRET; do
  [ -n "$(sed -n "s/^$key=//p" "$env_file" | tail -n 1)" ] \
    || die "$key is not set in $env_file (Google OAuth client; see infra/.env.prod.example)"
done
# Values copied unchanged from .env.prod.example (`change-me…`) pass the presence checks and even start the
# server, but Google login is then broken. Report only the key names.
placeholders="$(grep -E '^[A-Z0-9_]+=.*change-me' "$env_file" | cut -d= -f1 | sort -u | tr '\n' ' ' || true)"
[ -z "$placeholders" ] || die "still example placeholders (change-me) in $env_file: $placeholders"
[ -n "$(sed -n 's/^LOFT_ADMIN_BOOTSTRAP_EMAIL=//p' "$env_file" | tail -n 1)" ] \
  || echo "deploy: note: LOFT_ADMIN_BOOTSTRAP_EMAIL is empty, so no account becomes ADMIN" >&2

git pull --ff-only

commit="$(git rev-parse --short HEAD)"
export LOFT_IMAGE_TAG="$commit"

compose=(docker compose -f infra/compose.prod.yml --env-file "$env_file")

"${compose[@]}" --profile tunnel up -d --build

echo "deploy: waiting for server health..."
server_id="$("${compose[@]}" ps -q server)"
[ -n "$server_id" ] || die "server container not found"
for _ in $(seq 1 60); do
  status="$(docker inspect -f '{{.State.Health.Status}}' "$server_id")"
  case "$status" in
    healthy) break ;;
    unhealthy) "${compose[@]}" logs --tail 100 server >&2; die "server is unhealthy" ;;
  esac
  sleep 5
done
[ "$status" = "healthy" ] || { "${compose[@]}" logs --tail 100 server >&2; die "server not healthy after 5 minutes"; }

echo "deploy: smoke test..."
ws_origin="$(sed -n 's/^LOFT_WS_ALLOWED_ORIGINS=//p' "$env_file" | tail -n 1 | cut -d, -f1)"
bash infra/scripts/smoke.sh http://127.0.0.1:8088 "${ws_origin:-https://loft.jeeklee.com}" \
  || die "smoke test failed (the new version is running; check it or roll back)"
# The smoke cannot open /ws without a session; prove the deployed web image still proxies the WebSocket
# upgrade (and the forwarding headers) against a throwaway upstream.
bash infra/scripts/check-forwarded-headers.sh "loft-web:$commit" \
  || die "web image check failed (the new version is running; check it or roll back)"

echo "deploy: commit $commit ($(git log -1 --format=%s))"
"${compose[@]}" --profile tunnel images
"${compose[@]}" --profile tunnel ps
echo "deploy: done -> https://loft.jeeklee.com"
