#!/usr/bin/env bash
# Hermetic e2e (apps/web playwright.config.ts) inside a Docker container with no network (M21 X, ruling T5, N1).
#   corepack pnpm e2e:hermetic [--cpus LIST] [playwright args...]
#   e.g. corepack pnpm e2e:hermetic e2e/notices.spec.ts --repeat-each=3 --trace=retain-on-failure --output=/abs/dir
# Why: Chromium aborts in-flight requests with net::ERR_NETWORK_CHANGED whenever a host interface changes, and Docker
# veth churn on docker0 does that all the time on this host (N1). `--network none` gives the container its own network
# namespace with only loopback, so host netlink events never reach Chromium; un-stubbed /api calls also have nowhere
# to go (F29). Starting a `--network none` container creates no veth itself.
# No pnpm, no install, no network inside: the container runs the host's node_modules/.bin binaries with the host's
# Node (bind-mounted read-only at the same path, so the toolchain equals `corepack pnpm exec playwright test` on the
# host; the image's Node is 26), the image's Chromium (same Playwright 1.64.1 build), and the host's fonts, fontconfig,
# time zone and LANG (bind-mounted/passed through) so DOM layout and screenshots match a host run.
# The repo is mounted at its own path and the container runs with the caller's uid:gid (no root-owned files).
# --cpus LIST pins the container to those CPUs (docker --cpuset-cpus; `--cpus 0-3` = the M21 T1 "moderate" throttle,
# same as `taskset -c 0-3` on the host). An absolute --output/-o outside the repo is created and mounted.
# Env passed through: CHOKIDAR_USEPOLLING (default true), CI, LOFT_E2E_*, VITE_FEATURE_*, VITE_LOFT_*, PW_TEST_*, DEBUG.
# LOFT_E2E_HERMETIC_IMAGE overrides the pinned image; LOFT_E2E_HERMETIC_PRINT=1 prints the docker argv and exits.
# The host command `corepack pnpm --filter @loft/web e2e` still works for local work but is exposed to N1.
set -euo pipefail

image="${LOFT_E2E_HERMETIC_IMAGE:-mcr.microsoft.com/playwright:v1.64.1-noble@sha256:2f05f8a734509a7b3f26a912639488ee08f58a7b292d14d62271bcff9038768f}"
root="$(cd "$(dirname "$0")/../.." && pwd -P)"
web="$root/apps/web"
name="loft-e2e-hermetic-$$"

cpus=""
args=()
while [ $# -gt 0 ]; do
  case "$1" in
    --cpus) [ $# -ge 2 ] || { echo "e2e-hermetic: --cpus needs a CPU list (e.g. 0-3)" >&2; exit 2; }; cpus="$2"; shift 2 ;;
    --cpus=*) cpus="${1#--cpus=}"; shift ;;
    --) shift; args+=("$@"); break ;;
    *) args+=("$1"); shift ;;
  esac
done

node_path="$(command -v node)" || { echo "e2e-hermetic: node not found on PATH" >&2; exit 2; }
node_prefix="$(dirname "$(dirname "$(readlink -f "$node_path")")")"
node_major="$("$node_prefix/bin/node" -p 'process.versions.node.split(".")[0]')"
[ "$node_major" -ge 24 ] || { echo "e2e-hermetic: host node $node_major < 24 (repo engines)" >&2; exit 2; }
[ -x "$web/node_modules/.bin/playwright" ] || { echo "e2e-hermetic: run 'corepack pnpm install' first" >&2; exit 2; }

run=(docker run --rm --init --name "$name" --network none
  --user "$(id -u):$(id -g)" --shm-size 2g
  --volume "$root:$root" --volume "$node_prefix:$node_prefix:ro" --workdir "$web")
[ -n "$cpus" ] && run+=(--cpuset-cpus "$cpus")

# The repo may live under a symlinked path; mount the caller's spelling too so absolute paths in args resolve.
logical_root="$(cd "$(dirname "$0")/../.." && pwd)"
[ "$logical_root" != "$root" ] && run+=(--volume "$root:$logical_root")

# Same fonts and fontconfig (incl. its cache, so Chromium need not rescan) as the host.
for dir in /usr/share/fonts /usr/local/share/fonts /etc/fonts /usr/share/fontconfig /var/cache/fontconfig \
  "$HOME/.local/share/fonts" "$HOME/.fonts"; do
  [ -d "$dir" ] && run+=(--volume "$dir:$dir:ro")
done

# Absolute output dirs outside the repo are mounted through their parent (relative ones resolve under apps/web):
# Playwright removes and recreates the output dir itself, which fails on a mount point.
mount_out() {
  case "$1" in
    /*) local parent real; parent="$(dirname "$1")"; mkdir -p "$parent"; real="$(cd "$parent" && pwd -P)"
      case "$real/" in "$root"/*) ;; *) run+=(--volume "$real:$parent") ;; esac ;;
  esac
}
for ((i = 0; i < ${#args[@]}; i++)); do
  case "${args[$i]}" in
    --output=*) mount_out "${args[$i]#--output=}" ;;
    --output|-o) [ $((i + 1)) -lt ${#args[@]} ] && mount_out "${args[$((i + 1))]}" ;;
  esac
done

tz="${TZ:-}"
[ -z "$tz" ] && [ -r /etc/timezone ] && tz="$(cat /etc/timezone)"
envs=(HOME=/tmp/loft-e2e-home "TZ=${tz:-UTC}" "LANG=${LANG:-C.UTF-8}"
  "PATH=$web/node_modules/.bin:$root/node_modules/.bin:$node_prefix/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
  "CHOKIDAR_USEPOLLING=${CHOKIDAR_USEPOLLING:-true}")
for key in $(compgen -e); do
  case "$key" in
    LOFT_E2E_HERMETIC_*) ;;
    CI|DEBUG|LOFT_E2E_*|VITE_FEATURE_*|VITE_LOFT_*|PW_TEST_*) envs+=("$key=${!key}") ;;
  esac
done
for kv in "${envs[@]}"; do run+=(--env "$kv"); done

run+=("$image" playwright test)
run+=(${args[@]+"${args[@]}"})

if [ "${LOFT_E2E_HERMETIC_PRINT:-}" = 1 ]; then printf '%s\n' "${run[@]}"; exit 0; fi

# docker runs in the background so INT/TERM reach the trap at once (bash defers traps until a foreground child
# exits); removing the container ends `docker run`.
cleanup() { docker rm -f "$name" >/dev/null 2>&1 || true; }
trap cleanup EXIT
trap 'cleanup; exit 130' INT
trap 'cleanup; exit 143' TERM
"${run[@]}" &
status=0
wait $! || status=$?
exit "$status"
