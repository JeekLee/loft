#!/usr/bin/env bash
# Ensure the LiveKit/Caddy ingress rules on nsg-prod-app (M7 R4). Additive only: existing
# rules (SSH from the home host, all egress) are never changed or removed.
#
# usage: infra/oci/nsg.sh [--dry-run]
set -euo pipefail
# shellcheck source=infra/oci/lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"

# proto(6=tcp,17=udp) min max description
RULES=(
  "6 80 80 loft: Caddy HTTP (ACME HTTP-01 + redirect to https)"
  "6 443 443 loft: Caddy TLS (lk signalling, turn TURN/TLS via SNI)"
  "6 7881 7881 loft: LiveKit ICE/TCP"
  "17 3478 3478 loft: LiveKit TURN/UDP"
  "17 50000 50100 loft: LiveKit WebRTC media (UDP)"
)

nsg=$(nsg_id)
existing=$(ocx network nsg rules list --nsg-id "$nsg" --all --direction INGRESS --query data)
[ -n "$existing" ] || existing='[]'

missing='[]'
for r in "${RULES[@]}"; do
  read -r proto min max desc <<<"$r"
  opt=$([ "$proto" = 6 ] && echo tcp-options || echo udp-options)
  found=$(jq --arg p "$proto" --arg o "$opt" --argjson lo "$min" --argjson hi "$max" '
    [.[] | select(.protocol == $p and .source == "0.0.0.0/0" and .["is-stateless"] == false
      and .[$o]["destination-port-range"].min == $lo and .[$o]["destination-port-range"].max == $hi)] | length' <<<"$existing")
  if [ "$found" -gt 0 ]; then
    log "rule exists: proto $proto ports $min-$max from 0.0.0.0/0 ($desc)"
  else
    log "rule missing: proto $proto ports $min-$max from 0.0.0.0/0 ($desc)"
    missing=$(jq --arg p "$proto" --arg o "$opt" --argjson lo "$min" --argjson hi "$max" --arg d "$desc" \
      '. + [{direction: "INGRESS", protocol: $p, source: "0.0.0.0/0", sourceType: "CIDR_BLOCK",
             isStateless: false, description: $d,
             ($o | if . == "tcp-options" then "tcpOptions" else "udpOptions" end):
               {destinationPortRange: {min: $lo, max: $hi}}}]' <<<"$missing")
  fi
done

if [ "$(jq length <<<"$missing")" = 0 ]; then
  log "already exists: all ${#RULES[@]} loft ingress rules on $LOFT_OCI_NSG"
  exit 0
fi
log "adding $(jq length <<<"$missing") rule(s) to $LOFT_OCI_NSG"
run ocx network nsg rules add --nsg-id "$nsg" --security-rules "$missing" >/dev/null
[ "$DRY_RUN" = 1 ] || log "added"
