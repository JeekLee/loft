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
# same as `taskset -c 0-3` on the host).
# Env passed through: CHOKIDAR_USEPOLLING (default true), CI, DEBUG, PW_TEST_*, VITE_FEATURE_*, VITE_LOFT_*, and the
# specs' opt-ins: every LOFT_* (evidence dirs, phases, diagnostics) and *_EVIDENCE* / A2_* / G1_* — except secret-like
# names (LOFT_DB_*, LOFT_GOOGLE_*, LOFT_ADMIN_*, *PASS*, *SECRET*, *TOKEN*, *KEY*, *CREDENTIAL*, *AUTH*, *COOKIE*,
# *SESSION*), which are dropped with a warning that names the variable (never its value). Any other set
# LOFT_*/VITE_*/*EVIDENCE* variable that is not forwarded is also reported on stderr. Caller variables are forwarded by
# name only (`--env NAME`, docker reads the value from its own environment), so no value appears on the docker argv
# (`ps`, LOFT_E2E_HERMETIC_PRINT).
# Real-network opt-ins (LOFT_SC_REAL_WIDGET, LOFT_MF_REAL_WIDGET, LOFT_E2E_SOUNDCLOUD_REAL, any LOFT_*REAL* name) are
# refused: the container has no network, so those checks can only fail. Run them on the host
# (`corepack pnpm --filter @loft/web e2e <spec>`, live: `corepack pnpm e2e:live`).
# Paths: an absolute --output/-o outside the repo is mounted through its parent (Playwright recreates the dir). An
# absolute path value of a forwarded variable with a path-like name (*_DIR, *_PATH, *_EVIDENCE*, *_REPORT*) outside
# the repo is mounted read-write at the same path: an existing dir or file as is; a missing path with a file extension
# through its (created) parent, otherwise created as a dir (a warning names what is created). Absolute values of other
# names are forwarded but not mounted (warning). Mounting /, /tmp, /home, $HOME or a system dir is refused: nest the
# path one level deeper.
# LOFT_E2E_HERMETIC_IMAGE overrides the pinned image; LOFT_E2E_HERMETIC_PRINT=1 prints the docker argv and exits.
# The host command `corepack pnpm --filter @loft/web e2e` still works for local work but is exposed to N1.
set -euo pipefail

image="${LOFT_E2E_HERMETIC_IMAGE:-mcr.microsoft.com/playwright:v1.64.1-noble@sha256:2f05f8a734509a7b3f26a912639488ee08f58a7b292d14d62271bcff9038768f}"
root="$(cd "$(dirname "$0")/../.." && pwd -P)"
web="$root/apps/web"
name="loft-e2e-hermetic-$$"
die() { echo "e2e-hermetic: $*" >&2; exit 2; }
warn() { echo "e2e-hermetic: warning: $*" >&2; }

cpus=""
args=()
while [ $# -gt 0 ]; do
  case "$1" in
    --cpus) [ $# -ge 2 ] || die "--cpus needs a CPU list (e.g. 0-3)"; cpus="$2"; shift 2 ;;
    --cpus=*) cpus="${1#--cpus=}"; shift ;;
    --) shift; args+=("$@"); break ;;
    *) args+=("$1"); shift ;;
  esac
done

home_real="$(cd "$HOME" 2>/dev/null && pwd -P || echo "$HOME")"
# Directories too broad to bind-mount (secrets in $HOME; /tmp would share the container's HOME and temp files with
# the host; system dirs would hide the image's own files).
broad() {
  case "${1%/}" in
    ""|/tmp|/home|/usr|/usr/local|/usr/lib|/usr/share|/etc|/var|/opt|/root|"${HOME%/}"|"${home_real%/}") return 0 ;;
  esac
  return 1
}

node_path="$(command -v node)" || die "node not found on PATH"
node_prefix="$(dirname "$(dirname "$(readlink -f "$node_path")")")"
broad "$node_prefix" &&
  die "node resolves to $(readlink -f "$node_path"); its prefix $node_prefix is too broad to mount. Use a self-contained Node install (e.g. ~/.local/opt/node)."
node_major="$("$node_prefix/bin/node" -p 'process.versions.node.split(".")[0]')"
[ "$node_major" -ge 24 ] || die "host node $node_major < 24 (repo engines)"
[ -x "$web/node_modules/.bin/playwright" ] || die "run 'corepack pnpm install' first"

run=(docker run --rm --init --name "$name" --network none
  --user "$(id -u):$(id -g)" --shm-size 2g
  --volume "$root:$root" --volume "$node_prefix:$node_prefix:ro" --workdir "$web")
[ -n "$cpus" ] && run+=(--cpuset-cpus "$cpus")

mounted=("$root")
add_mount() { # <host real path> <container path> [:ro]
  local m
  for m in "${mounted[@]}"; do [ "$m" = "$2" ] && return 0; done
  mounted+=("$2"); run+=(--volume "$1:$2${3:-}")
}

# The repo may live under a symlinked path; mount the caller's spelling too so absolute paths in args resolve.
logical_root="$(cd "$(dirname "$0")/../.." && pwd)"
[ "$logical_root" != "$root" ] && add_mount "$root" "$logical_root"

# Same fonts and fontconfig (incl. its cache, so Chromium need not rescan) as the host.
for dir in /usr/share/fonts /usr/local/share/fonts /etc/fonts /usr/share/fontconfig /var/cache/fontconfig \
  "$HOME/.local/share/fonts" "$HOME/.fonts"; do
  [ -d "$dir" ] && add_mount "$dir" "$dir" :ro
done

under_root() { case "$1/" in "$root"/*) return 0 ;; esac; return 1; }

# Absolute output dirs outside the repo are mounted through their parent (relative ones resolve under apps/web):
# Playwright removes and recreates the output dir itself, which fails on a mount point.
mount_out() {
  case "$1" in
    /*) local parent real; parent="$(dirname "$1")"
      broad "$parent" && die "output $1: parent $parent is too broad to mount; nest it one level deeper (e.g. $parent/runs/$(basename "$1"))"
      mkdir -p "$parent"; real="$(cd "$parent" && pwd -P)"
      under_root "$real" || add_mount "$real" "$parent" ;;
  esac
}
for ((i = 0; i < ${#args[@]}; i++)); do
  case "${args[$i]}" in
    --output=*) mount_out "${args[$i]#--output=}" ;;
    --output|-o) [ $((i + 1)) -lt ${#args[@]} ] && mount_out "${args[$((i + 1))]}" ;;
  esac
done

# An absolute path value of a forwarded variable with a path-like name (evidence dir, mock dir, report file) is
# mounted at the same path. Other names are never mounted: a value that only looks like a path must not create or
# expose a host directory.
path_like() {
  case "$1" in
    *_DIR|*_PATH|*_EVIDENCE*|*_REPORT*) return 0 ;;
  esac
  return 1
}
mount_env_path() { # <var> <value>
  local path="$2" target real
  case "$path" in /*) ;; *) return 0 ;; esac
  if ! path_like "$1"; then warn "$1 has an absolute path value but is not mounted (only *_DIR, *_PATH, *_EVIDENCE*, *_REPORT* names are)"; return 0; fi
  if [ -d "$path" ] || [ -f "$path" ]; then target="$path"
  else
    case "$(basename "$path")" in
      ?*.?*) target="$(dirname "$path")" ;; # a file to be written: mount its directory
      *) target="$path" ;;
    esac
  fi
  broad "$target" && die "$1=$path: $target is too broad to mount; nest it one level deeper"
  if [ ! -e "$target" ]; then warn "$1: creating $target on the host to mount it"; mkdir -p "$target"; fi
  if [ -d "$target" ]; then real="$(cd "$target" && pwd -P)"; else real="$(readlink -f "$target")"; fi
  under_root "$real" || add_mount "$real" "$target"
}

secret_like() {
  case "$1" in
    LOFT_DB_*|LOFT_REDIS_*|LOFT_GOOGLE_*|LOFT_ADMIN_*|*PASS*|*SECRET*|*TOKEN*|*KEY*|*CREDENTIAL*|*AUTH*|*COOKIE*|*SESSION*) return 0 ;;
  esac
  return 1
}

# Opt-ins that reach the real internet (SoundCloud widget/API) cannot pass in a --network none container.
needs_network() {
  case "$1" in
    LOFT_*REAL*) return 0 ;;
  esac
  return 1
}

tz="${TZ:-}"
[ -z "$tz" ] && [ -r /etc/timezone ] && tz="$(cat /etc/timezone)"
[ -z "$tz" ] && [ -L /etc/localtime ] && tz="$(readlink /etc/localtime | sed 's#.*/zoneinfo/##')"
envs=("HOME=/tmp/$name-home" "TZ=${tz:-UTC}" "LANG=${LANG:-C.UTF-8}"
  "PATH=$web/node_modules/.bin:$root/node_modules/.bin:$node_prefix/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
  "CHOKIDAR_USEPOLLING=${CHOKIDAR_USEPOLLING:-true}")
# `envs` are computed NAME=VALUE pairs (not secrets); `names` are caller variables, forwarded by name only.
names=()
for key in $(compgen -e); do
  case "$key" in
    LOFT_E2E_HERMETIC_*|CHOKIDAR_USEPOLLING) continue ;;
    CI|DEBUG|PW_TEST_*|VITE_FEATURE_*|VITE_LOFT_*) names+=("$key"); continue ;;
  esac
  case "$key" in
    LOFT_*|*_EVIDENCE*|A2_*|G1_*)
      if secret_like "$key"; then warn "$key is set but not forwarded (secret-like name)"; continue; fi
      if needs_network "$key" && [ -n "${!key}" ]; then
        die "$key needs the real network, which the hermetic container does not have. Run that spec on the host: unset $key here and use \`corepack pnpm --filter @loft/web e2e <spec>\` (or \`corepack pnpm e2e:live\` for live specs)."
      fi
      names+=("$key"); mount_env_path "$key" "${!key}" ;;
    VITE_*) warn "$key is set but not forwarded (only VITE_FEATURE_*/VITE_LOFT_* are)" ;;
  esac
done
for kv in "${envs[@]}"; do run+=(--env "$kv"); done
for key in ${names[@]+"${names[@]}"}; do run+=(--env "$key"); done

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
