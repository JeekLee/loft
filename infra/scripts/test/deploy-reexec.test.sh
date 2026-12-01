#!/usr/bin/env bash
# Exercise the real deploy entry point in a sandbox with fake git/ssh/docker and a synthetic env file.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export FAKE_DEPLOY_ROOT="$work/repo" FAKE_DEPLOY_STATE="$work/state"
mkdir -p "$work/bin" "$FAKE_DEPLOY_ROOT/infra/scripts/lib" "$FAKE_DEPLOY_STATE"
mkdir -p "$FAKE_DEPLOY_ROOT/infra/cloudflared" "$FAKE_DEPLOY_ROOT/infra/livekit"
cp "$here/../../livekit/livekit.yaml" "$FAKE_DEPLOY_ROOT/infra/livekit/"
cp "$here/../render-cloudflared.py" "$FAKE_DEPLOY_ROOT/infra/scripts/"
cp "$here/../../cloudflared/loft.yml" "$FAKE_DEPLOY_ROOT/infra/cloudflared/"
cp "$here/../deploy.sh" "$work/original.sh"
cp "$here/../lib/"*.sh "$FAKE_DEPLOY_ROOT/infra/scripts/lib/"
# The pulled script has new top-level code: it can only run by restarting from the beginning.
{
  echo '#!/usr/bin/env bash'
  echo 'jq -cn --arg marker "${LOFT_DEPLOY_REEXEC:-}" --args '\''{marker: $marker, args: $ARGS.positional}'\'' "$@" >"$FAKE_DEPLOY_STATE/reexec"'
  cat "$work/original.sh"
} >"$FAKE_DEPLOY_STATE/updated.sh"
cat >"$work/bin/git" <<'FAKE'
#!/usr/bin/env bash
set -euo pipefail
case "$*" in
  'rev-parse --show-toplevel') echo "$FAKE_DEPLOY_ROOT" ;;
  'rev-parse --git-dir' | 'rev-parse --git-common-dir') echo .git ;;
  'rev-parse --abbrev-ref HEAD') echo main ;;
  'status --porcelain') ;;
  'rev-parse HEAD' | 'rev-parse --short HEAD') cat "$FAKE_DEPLOY_STATE/head" ;;
  'pull --ff-only')
    echo pull >>"$FAKE_DEPLOY_STATE/pulls"
    [ "$FAKE_PULL" != fail ] || exit 17
    if [ "$FAKE_PULL" = change ]; then
      # A repeated pull would advance again: the env marker must prevent it altogether.
      echo "after-$(wc -l <"$FAKE_DEPLOY_STATE/pulls")" >"$FAKE_DEPLOY_STATE/head"
      cp "$FAKE_DEPLOY_STATE/updated.sh" "$FAKE_DEPLOY_ROOT/infra/scripts/deploy.sh.new"
      mv "$FAKE_DEPLOY_ROOT/infra/scripts/deploy.sh.new" "$FAKE_DEPLOY_ROOT/infra/scripts/deploy.sh"
    fi ;;
  *) echo "unexpected fake git call: $*" >&2; exit 99 ;;
esac
FAKE
cat >"$work/bin/ssh" <<'FAKE'
#!/usr/bin/env bash
case "$*" in
  *'uname -m') echo aarch64 ;;
  *'test -e /opt/loft/state/tunnel-armed') exit 1 ;;
  *'cat /opt/loft/state/deployed-tags') echo abcdef0 ;;
  *'bash -s') cat >/dev/null ;;
  *) echo "unexpected fake ssh call: $*" >&2; exit 99 ;;
esac
FAKE
cat >"$work/bin/docker" <<'FAKE'
#!/usr/bin/env bash
# Stop before any build or deployment. Record the commit selected by the real script.
echo "$LOFT_IMAGE_TAG" >"$FAKE_DEPLOY_STATE/build"
exit 73
FAKE
printf '#!/usr/bin/env bash\necho aarch64\n' >"$work/bin/uname"
printf '#!/usr/bin/env bash\nexit 99\n' >"$work/bin/zstd"
printf '#!/usr/bin/env bash\nexit 1\n' >"$work/bin/timeout"
chmod +x "$work/bin/"*
export PATH="$work/bin:$PATH"
export LOFT_DEPLOY_ENV_FILE="$work/synthetic.env"
unset LOFT_DEPLOY_REEXEC LOFT_DEPLOY_ALLOW_WORKTREE
touch "$work/credentials"
cat >"$LOFT_DEPLOY_ENV_FILE" <<EOF
LOFT_DEPLOY_HOST=example-host
LOFT_OCI_IP=203.0.113.10
LOFT_LIVEKIT_INTERFACE=eth0
LOFT_CLOUDFLARED_TUNNEL_ID=11111111-2222-4333-8444-555555555555
LOFT_STORAGE_OCI_NAMESPACE=example-namespace
LOFT_STORAGE_OCI_BUCKET=example-uploads
LOFT_STORAGE_OCI_REGION=ap-chuncheon-1
LOFT_BACKUP_NAMESPACE=example-namespace
LOFT_BACKUP_BUCKET=example-backups
LOFT_JWT_ACTIVE_KID=test
LOFT_JWT_ACTIVE_SECRET_B64=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
LOFT_DB_USER=test
LOFT_DB_PASSWORD=test
LOFT_REDIS_PASSWORD=deadc0de
LOFT_WS_ALLOWED_ORIGINS=https://example.test
LOFT_CLOUDFLARED_CREDENTIALS=$work/credentials
LOFT_GOOGLE_CLIENT_ID=test
LOFT_GOOGLE_CLIENT_SECRET=test
LIVEKIT_API_KEY=test
LIVEKIT_API_SECRET=test
EOF

run_case() {
  local name="$1" expected="$2" status=0
  shift 2
  cp "$work/original.sh" "$FAKE_DEPLOY_ROOT/infra/scripts/deploy.sh"
  rm -f "$FAKE_DEPLOY_STATE/"{pulls,reexec,build}
  echo before >"$FAKE_DEPLOY_STATE/head"
  bash "$FAKE_DEPLOY_ROOT/infra/scripts/deploy.sh" "$@" >"$work/output" 2>&1 || status=$?
  if [ "$status" != "$expected" ]; then cat "$work/output" >&2; echo "FAIL $name: exit $status, expected $expected" >&2; exit 1; fi
  echo "ok   $name"
}

export FAKE_PULL=change
run_case 'changed HEAD executes the updated script once' 73
[ "$(wc -l <"$FAKE_DEPLOY_STATE/pulls")" = 1 ]
jq -e '.marker == "1" and .args == []' "$FAKE_DEPLOY_STATE/reexec" >/dev/null
[ "$(cat "$FAKE_DEPLOY_STATE/build")" = after-1 ]
run_case 're-exec preserves empty arguments, spaces and globs' 73 '' 'two words' '*'
jq -e '.marker == "1" and .args == ["", "two words", "*"]' "$FAKE_DEPLOY_STATE/reexec" >/dev/null
[ "$(wc -l <"$FAKE_DEPLOY_STATE/pulls")" = 1 ]

export FAKE_PULL=unchanged
run_case 'unchanged HEAD continues without re-exec' 73
[ "$(wc -l <"$FAKE_DEPLOY_STATE/pulls")" = 1 ]
[ ! -e "$FAKE_DEPLOY_STATE/reexec" ]
[ "$(cat "$FAKE_DEPLOY_STATE/build")" = before ]

export FAKE_PULL=fail
run_case 'failed pull stops before re-exec or build' 17
[ ! -e "$FAKE_DEPLOY_STATE/reexec" ] && [ ! -e "$FAKE_DEPLOY_STATE/build" ]

export FAKE_PULL=change LOFT_DEPLOY_REEXEC=1
run_case 're-exec marker skips another pull' 73
[ ! -e "$FAKE_DEPLOY_STATE/pulls" ] && [ ! -e "$FAKE_DEPLOY_STATE/reexec" ]
unset LOFT_DEPLOY_REEXEC

run_case 'status remains read-only and skips pull' 0 --status
[ ! -e "$FAKE_DEPLOY_STATE/pulls" ] && [ ! -e "$FAKE_DEPLOY_STATE/build" ]
run_case 'rollback validates deployed tags without pulling' 1 --rollback fedcba0
grep -q 'fedcba0 is not a deployed tag' "$work/output"
[ ! -e "$FAKE_DEPLOY_STATE/pulls" ] && [ ! -e "$FAKE_DEPLOY_STATE/build" ]
export LOFT_DEPLOY_ALLOW_WORKTREE=1
run_case 'worktree test mode still skips pull' 73
[ ! -e "$FAKE_DEPLOY_STATE/pulls" ] && [ ! -e "$FAKE_DEPLOY_STATE/reexec" ]
echo 'deploy-reexec: all checks passed'
