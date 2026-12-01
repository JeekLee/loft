#!/usr/bin/env bash
# External smoke for the production LiveKit on the OCI VM (M7 O3). Run it from a host OUTSIDE OCI (the home host):
#   bash infra/scripts/livekit-smoke.sh [env-file]
# env-file (default: infra/.env.prod of this checkout) must hold LIVEKIT_API_KEY / LIVEKIT_API_SECRET; values are
# never printed (they reach lk only through the environment, never argv).
#
# Checks:
#   1. lk./turn. hostnames resolve to the same address; https://<lk>/ answers "OK"; /rtc/validate accepts a token.
#   2. :443 presents a valid certificate for both names (SNI split by Caddy).
#   3. media over UDP: `lk load-test` (1 audio publisher + 1 subscriber) from a throwaway container; the server's
#      "participant active" log must show connectionType udp and a selected non-relay UDP pair on a port in
#      50000-50100.
#   4. TURN/TLS fallback: the same test from a container whose own netns rejects all UDP and TCP 7881 to the VM
#      (iptables inside the container: nothing changes on this host), so the only way in is turn.<domain>:443;
#      the selected pair must use a relay candidate.
# Evidence (server log lines) goes to stdout. Needs: docker, curl, openssl, dig, ssh alias for the VM.
# Environment: LOFT_DEPLOY_HOST (example-host), LOFT_LK_HOST (lk.loft.jeeklee.com),
#   LOFT_LK_TURN_HOST (turn.loft.jeeklee.com), LOFT_LK_SMOKE_DURATION (15s), LOFT_LK_CLI (path to an lk binary;
#   default: pinned release downloaded and checksum-verified into ~/.cache/loft-tools).
set -euo pipefail
# shellcheck source=infra/scripts/lib/operational-env.sh
. "$(dirname "$0")/lib/operational-env.sh"

LK_VERSION=2.19.1
CLIENT_IMAGE=debian:bookworm-20261020-slim
# iptables for the relay-only client netns, pinned to the bookworm package of that image.
IPTABLES_PKG=iptables=1.8.9-2
host=${LOFT_DEPLOY_HOST:?Set LOFT_DEPLOY_HOST}
lk_host=${LOFT_LK_HOST:-lk.loft.jeeklee.com}
turn_host=${LOFT_LK_TURN_HOST:-turn.loft.jeeklee.com}
duration=${LOFT_LK_SMOKE_DURATION:-15s}
# The slim client image has no CA bundle; lend it this host's (read-only).
CA_BUNDLE=${LOFT_LK_CA_BUNDLE:-/etc/ssl/certs/ca-certificates.crt}
repo_root=$(cd "$(dirname "$0")/../.." && pwd)
env_file=${1:-$repo_root/infra/.env.prod}

fails=0
pass() { echo "PASS  $*"; }
fail() { echo "FAIL  $*"; fails=$((fails + 1)); }
die() { echo "livekit-smoke: $*" >&2; exit 1; }

[ -r "$env_file" ] || die "cannot read $env_file"
[ -r "$CA_BUNDLE" ] || die "cannot read CA bundle $CA_BUNDLE (set LOFT_LK_CA_BUNDLE)"
read_key() { sed -n "s/^$1=//p" "$env_file" | tail -n1; }
LIVEKIT_API_KEY=$(read_key LIVEKIT_API_KEY)
LIVEKIT_API_SECRET=$(read_key LIVEKIT_API_SECRET)
{ [ -n "$LIVEKIT_API_KEY" ] && [ -n "$LIVEKIT_API_SECRET" ]; } || die "LIVEKIT_API_KEY/LIVEKIT_API_SECRET missing in $env_file"
case "$LIVEKIT_API_KEY$LIVEKIT_API_SECRET" in *change-me*) die "placeholder LiveKit keys in $env_file" ;; esac
export LIVEKIT_API_KEY LIVEKIT_API_SECRET

# --- lk CLI (pinned, checksum-verified, never installed system-wide) ---
lk=${LOFT_LK_CLI:-}
if [ -z "$lk" ]; then
  case "$(uname -m)" in aarch64 | arm64) arch=arm64 ;; x86_64 | amd64) arch=amd64 ;; *) die "unsupported arch" ;; esac
  dir=$HOME/.cache/loft-tools/lk-$LK_VERSION
  lk=$dir/lk
  if [ ! -x "$lk" ]; then
    mkdir -p "$dir"
    tarball=lk_${LK_VERSION}_linux_${arch}.tar.gz
    base=https://github.com/livekit/livekit-cli/releases/download/v$LK_VERSION
    curl -fsSL -o "$dir/$tarball" "$base/$tarball"
    curl -fsSL -o "$dir/checksums.txt" "$base/checksums.txt"
    (cd "$dir" && awk -v f="$tarball" '$2 == f' checksums.txt | sha256sum -c --quiet -) || die "lk checksum mismatch"
    tar -C "$dir" -xzf "$dir/$tarball" lk
  fi
fi
"$lk" --version >/dev/null || die "lk CLI at $lk does not run"

# --- 1. DNS + signalling ---
ip=$(dig +short "$lk_host" A | tail -n1)
turn_ip=$(dig +short "$turn_host" A | tail -n1)
[ -n "$ip" ] || die "$lk_host does not resolve"
if [ "$ip" = "$turn_ip" ]; then pass "DNS $lk_host = $turn_host = $ip"; else fail "DNS $lk_host=$ip $turn_host=${turn_ip:-none}"; fi

body=$(curl -fsS --max-time 10 "https://$lk_host/" || true)
if [ "$body" = OK ]; then pass "GET https://$lk_host/ -> OK"; else fail "GET https://$lk_host/ -> '${body:0:80}'"; fi

token=$("$lk" token create --join --room loft-smoke-validate --identity smoke-validate --valid-for 2m --token-only 2>/dev/null)
code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 10 "https://$lk_host/rtc/validate?access_token=$token")
if [ "$code" = 200 ]; then pass "GET /rtc/validate (valid token) -> 200"; else fail "GET /rtc/validate (valid token) -> $code"; fi
code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 10 "https://$lk_host/rtc/validate?access_token=invalid")
if [ "$code" = 401 ]; then pass "GET /rtc/validate (bad token) -> 401"; else fail "GET /rtc/validate (bad token) -> $code"; fi
unset token

# --- 2. certificates on :443 (by SNI) ---
for name in "$lk_host" "$turn_host"; do
  out=$(openssl s_client -connect "$ip:443" -servername "$name" -verify_hostname "$name" -verify_return_error \
    </dev/null 2>/dev/null || true)
  cert=$(printf '%s\n' "$out" | openssl x509 -noout -subject -issuer -enddate 2>/dev/null | tr '\n' ' ' || true)
  if printf '%s\n' "$out" | grep -q 'Verify return code: 0 (ok)'; then
    pass "TLS $ip:443 SNI $name verified: $cert"
  else
    fail "TLS $ip:443 SNI $name not verified: ${cert:-no certificate}"
  fi
done

# --- 3./4. media ---
# Server-side evidence: LiveKit logs "participant active" (info) with connectionType and the candidate list, the
# selected pair marked [selected:1].
server_evidence() { # room since
  # shellcheck disable=SC2029 # the timestamp is meant to expand here
  ssh "$host" "docker logs --since '$2' loft-livekit-1 2>&1" | grep -F 'participant active' | grep "\"room\": \"$1\"" || true
}

run_load_test() { # room relay-only(0|1)
  local setup=":"
  local caps=()
  if [ "$2" = 1 ]; then
    caps=(--cap-add NET_ADMIN)
    # Block every UDP packet and ICE/TCP to the VM inside this container only; TCP 443 (TURN/TLS) stays open.
    setup="apt-get -qq update >/dev/null && apt-get -qq install -y --no-install-recommends $IPTABLES_PKG >/dev/null \
      && iptables -A OUTPUT -d $ip -p udp -j REJECT && iptables -A OUTPUT -d $ip -p tcp --dport 7881 -j REJECT \
      && iptables -S OUTPUT | grep -- '-d $ip' | sed 's/^/client netns: /'"
  fi
  docker run --rm "${caps[@]}" -e LIVEKIT_API_KEY -e LIVEKIT_API_SECRET \
    -v "$lk:/usr/local/bin/lk:ro" -v "$CA_BUNDLE:/etc/ssl/certs/ca-certificates.crt:ro" "$CLIENT_IMAGE" sh -c "$setup && \
      lk --url wss://$lk_host load-test --room $1 --audio-publishers 1 --subscribers 1 --duration $duration"
}

check_media() { # label room relay-only expect
  local since out ev
  since=$(date -u +%Y-%m-%dT%H:%M:%SZ)
  echo "--- $1: lk load-test room $2 ($duration)"
  out=$(run_load_test "$2" "$3" 2>&1) || { printf '%s\n' "$out"; fail "$1: lk load-test failed"; return; }
  printf '%s\n' "$out" | grep -E 'client netns|Sub 1|Total' || true
  sleep 2
  ev=$(server_evidence "$2" "$since")
  [ -n "$ev" ] || { fail "$1: no 'participant active' log for room $2"; return; }
  if ! printf '%s\n' "$out" | grep -qE 'Total +│ 1/1'; then fail "$1: subscriber did not receive the audio track"; fi
  # Per participant: connectionType and the selected pair(s) ([local] = SFU side, [remote] = this client; LiveKit
  # masks client addresses).
  local n=0 bad=0 line ctype sel port
  while IFS= read -r line; do
    n=$((n + 1))
    ctype=$(printf '%s\n' "$line" | grep -oE '"connectionType": "[a-z]+"' | cut -d'"' -f4)
    sel=$(printf '%s\n' "$line" | grep -oE '"\[(local|remote)\]\[selected:1\][^"]*"' | tr -d '"')
    echo "server: $(printf '%s\n' "$line" | grep -oE '"participant": "[^"]*"' | cut -d'"' -f4) connectionType=$ctype"
    printf '%s\n' "$sel" | sed 's/^/          /'
    case "$4" in
      udp)
        [ "$ctype" = udp ] || bad=1
        if printf '%s\n' "$sel" | grep -q relay; then bad=1; fi
        printf '%s\n' "$sel" | grep -qE "^\[local\].* udp4 (host|srflx) $ip:" || bad=1
        while IFS= read -r port; do
          { [ "$port" -ge 50000 ] && [ "$port" -le 50100 ]; } || bad=1
        done < <(printf '%s\n' "$sel" | grep -E '^\[local\]' | grep -oE "udp4 (host|srflx) $ip:[0-9]+" | sed 's/.*://')
        ;;
      relay)
        [ "$ctype" = turn ] || bad=1
        printf '%s\n' "$sel" | grep -qE '^\[remote\].* relay ' || bad=1
        ;;
    esac
  done <<<"$ev"
  if [ "$bad" = 0 ]; then pass "$1: $n participants, selected pairs as expected ($4)"; else fail "$1: selected pairs not $4"; fi
}

stamp=$(date -u +%Y%m%d%H%M%S)
check_media "UDP media" "loft-smoke-udp-$stamp" 0 udp
check_media "TURN/TLS fallback" "loft-smoke-relay-$stamp" 1 relay

echo
if [ "$fails" = 0 ]; then echo "livekit-smoke: all checks passed"; else echo "livekit-smoke: $fails check(s) failed"; exit 1; fi
