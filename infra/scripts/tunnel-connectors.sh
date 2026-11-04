#!/usr/bin/env bash
# Show the live connectors of the Cloudflare tunnel `loft` and where they come from (read-only).
# Used by the cutover and rollback runbook (docs/runbooks/cutover-oci.md) to prove which host serves the site.
#
#   tunnel-connectors.sh [--expect home|oci|both|none|no-oci] [--wait SECONDS]
#
#   --expect  exit 1 unless the connectors are exactly: only the home host, only the OCI VM, one of each, none,
#             or (no-oci) no OCI and no unknown connector, home allowed — the gate before starting anything at
#             home in a rollback
#   --wait    with --expect: poll every 5 s for up to SECONDS until the expectation holds (a stopped connector
#             takes a few seconds to disappear; a failed `tunnel info` is retried until the deadline)
#
# Needs ~/.cloudflared/cert.pem (the tunnel login cert; TUNNEL_ORIGIN_CERT overrides). Runs
# `cloudflared --config /dev/null tunnel info <id>`: without `--config /dev/null` a ~/.cloudflared/config.yml
# with another `tunnel:` wins over the argument and you see the wrong tunnel (KI-020).
# Run it on the home host. Environment: LOFT_HOME_EGRESS_IP (default: this host's public IPv4, asked from
# https://1.1.1.1/cdn-cgi/trace at start; the home IP is not kept in the repo), LOFT_OCI_IP (default
# 140.245.68.250, the VM's reserved IP).
set -euo pipefail

die() {
  echo "tunnel-connectors: $*" >&2
  exit 2
}

expect="" wait_s=0
while [ $# -gt 0 ]; do
  case "$1" in
    --expect) expect="${2:?}"; shift 2 ;;
    --wait) wait_s="${2:?}"; shift 2 ;;
    -h | --help) sed -n '2,19p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) die "unknown argument: $1 (see --help)" ;;
  esac
done
case "$expect" in "" | home | oci | both | none | no-oci) ;; *) die "--expect is home, oci, both, none or no-oci" ;; esac

root="$(cd "$(dirname "$0")/../.." && pwd)"
tunnel_id="$(sed -n 's/^tunnel: *//p' "$root/infra/cloudflared/loft.yml")"
[ -n "$tunnel_id" ] || die "no tunnel id in infra/cloudflared/loft.yml"
cert="${TUNNEL_ORIGIN_CERT:-$HOME/.cloudflared/cert.pem}"
[ -r "$cert" ] || die "cannot read the tunnel login cert $cert"
home_ip="${LOFT_HOME_EGRESS_IP:-}"
if [ -z "$home_ip" ]; then
  home_ip="$(curl -fsS --max-time 10 https://1.1.1.1/cdn-cgi/trace | sed -n 's/^ip=//p')" || true
  [ -n "$home_ip" ] || die "cannot find this host's public IP; set LOFT_HOME_EGRESS_IP"
fi
oci_ip="${LOFT_OCI_IP:-140.245.68.250}"

info() {
  if command -v cloudflared >/dev/null; then
    cloudflared --config /dev/null tunnel --origincert "$cert" info -o json "$tunnel_id" 2>/dev/null
  else
    docker run --rm --user "$(id -u):$(id -g)" -v "$cert:/cert.pem:ro" cloudflare/cloudflared:2026.10.3 \
      --config /dev/null tunnel --origincert /cert.pem info -o json "$tunnel_id" 2>/dev/null
  fi
}

# Prints the connector table; the last line is "summary <home> <oci> <other>".
report() {
  python3 -c '
import json, sys
tunnel_id, home_ip, oci_ip = sys.argv[1:4]
d = json.load(sys.stdin)
if d.get("id") != tunnel_id:
    sys.exit("tunnel-connectors: cloudflared answered for tunnel %r, not %s" % (d.get("name"), tunnel_id))
counts = {"home": 0, "oci": 0, "other": 0}
print("tunnel %s (%s): %d connector(s)" % (d["name"], d["id"], len(d.get("conns") or [])))
for c in d.get("conns") or []:
    ips = sorted({x.get("origin_ip", "?") for x in c.get("conns") or []})
    where = "home" if ips == [home_ip] else "oci" if ips == [oci_ip] else "other"
    counts[where] += 1
    edges = ",".join(sorted(x.get("colo_name", "?") for x in c.get("conns") or []))
    print("  %-5s %s cloudflared %s %s origin %s edges %s" % (where, c.get("id"), c.get("version"), c.get("arch"), "/".join(ips), edges))
print("summary %d %d %d" % (counts["home"], counts["oci"], counts["other"]))
' "$tunnel_id" "$home_ip" "$oci_ip"
}

matches() { # <home> <oci> <other>
  case "$expect" in
    home) [ "$1" -ge 1 ] && [ "$2" = 0 ] && [ "$3" = 0 ] ;;
    oci) [ "$1" = 0 ] && [ "$2" -ge 1 ] && [ "$3" = 0 ] ;;
    both) [ "$1" -ge 1 ] && [ "$2" -ge 1 ] && [ "$3" = 0 ] ;;
    none) [ "$1" = 0 ] && [ "$2" = 0 ] && [ "$3" = 0 ] ;;
    no-oci) [ "$2" = 0 ] && [ "$3" = 0 ] ;;
  esac
}

deadline=$((SECONDS + wait_s))
while :; do
  if ! json="$(info)"; then
    [ "$SECONDS" -lt "$deadline" ] || die "cloudflared tunnel info failed (cert, network?)"
    echo "tunnel-connectors: tunnel info failed; retrying" >&2
    sleep 5
    continue
  fi
  out="$(report <<<"$json")" || exit 2
  summary="$(tail -n 1 <<<"$out")"
  read -r _ n_home n_oci n_other <<<"$summary"
  if [ -z "$expect" ] || matches "$n_home" "$n_oci" "$n_other" || [ "$SECONDS" -ge "$deadline" ]; then
    break
  fi
  sleep 5
done
sed '$d' <<<"$out"
echo "tunnel-connectors: home $n_home, oci $n_oci, other $n_other"
if [ -n "$expect" ]; then
  if matches "$n_home" "$n_oci" "$n_other"; then
    echo "tunnel-connectors: OK (expected $expect)"
  else
    echo "tunnel-connectors: NOT as expected ($expect)" >&2
    exit 1
  fi
fi
