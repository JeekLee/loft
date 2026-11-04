#!/usr/bin/env bash
# Ensure prod-app-01's primary private IP carries the reserved public IP prod-app-ip-01
# (M7 R3). The first run swaps out the ephemeral IP: OCI must delete the ephemeral IP before
# a reserved one can be assigned, so the VM loses its public address (inbound SSH and
# outbound internet) for a few seconds. That step needs --yes.
#
# usage: infra/oci/public-ip.sh [--dry-run] [--yes]
set -euo pipefail
# shellcheck source=infra/oci/lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"

prod=$(compartment_id "$LOFT_OCI_PROD_COMPARTMENT")
inst=$(instance_id)
vnic=$(primary_vnic_id "$inst")
[ -n "$vnic" ] || die "no primary VNIC on $LOFT_OCI_INSTANCE"
priv=$(primary_private_ip_id "$vnic")

reserved=$(ocx network public-ip list -c "$prod" --scope REGION --lifetime RESERVED --all \
  --query "data[?\"display-name\"=='$LOFT_OCI_RESERVED_IP']|[0]")
if [ -z "$reserved" ] || [ "$reserved" = null ]; then
  log "reserved IP $LOFT_OCI_RESERVED_IP: missing → create (unassigned)"
  if [ "$DRY_RUN" = 1 ]; then
    log "DRY-RUN would run: oci network public-ip create -c <$LOFT_OCI_PROD_COMPARTMENT> --lifetime RESERVED --display-name $LOFT_OCI_RESERVED_IP"
    reserved_id="<new>"
    reserved_ip="<new>"
  else
    reserved=$(ocx network public-ip create -c "$prod" --lifetime RESERVED \
      --display-name "$LOFT_OCI_RESERVED_IP" --wait-for-state AVAILABLE --query data)
    reserved_id=$(jq -r .id <<<"$reserved")
    reserved_ip=$(jq -r '."ip-address"' <<<"$reserved")
    log "reserved IP $LOFT_OCI_RESERVED_IP created: $reserved_ip"
  fi
else
  reserved_id=$(jq -r .id <<<"$reserved")
  reserved_ip=$(jq -r '."ip-address"' <<<"$reserved")
  log "reserved IP $LOFT_OCI_RESERVED_IP exists: $reserved_ip ($(jq -r '."lifecycle-state"' <<<"$reserved"))"
fi

# What the primary private IP carries now (ephemeral, the reserved one, or nothing).
current=$(ocx network public-ip get --private-ip-id "$priv" --query data 2>/dev/null || true)
if [ -n "$current" ] && [ "$(jq -r .id <<<"$current")" = "$reserved_id" ]; then
  log "already assigned: $LOFT_OCI_INSTANCE primary private IP → $reserved_ip (RESERVED)"
  exit 0
fi

if [ -n "$current" ]; then
  cur_id=$(jq -r .id <<<"$current")
  cur_ip=$(jq -r '."ip-address"' <<<"$current")
  cur_life=$(jq -r .lifetime <<<"$current")
  log "current public IP on the primary private IP: $cur_ip ($cur_life)"
  [ "$cur_life" = EPHEMERAL ] || die "a different RESERVED IP ($cur_ip) is assigned; refusing to touch it"
  if [ "$DRY_RUN" = 1 ]; then
    log "DRY-RUN would delete the ephemeral $cur_ip and assign $LOFT_OCI_RESERVED_IP ($reserved_ip)"
    exit 0
  fi
  [ "$ASSUME_YES" = 1 ] || die "swapping $cur_ip → $LOFT_OCI_RESERVED_IP drops the VM's public address for seconds; rerun with --yes"
  log "$(date -u +%FT%TZ) deleting ephemeral $cur_ip"
  ocx network public-ip delete --public-ip-id "$cur_id" --force --wait-for-state TERMINATED >/dev/null
else
  log "no public IP on the primary private IP"
  if [ "$DRY_RUN" = 1 ]; then
    log "DRY-RUN would assign $LOFT_OCI_RESERVED_IP ($reserved_ip)"
    exit 0
  fi
fi

log "$(date -u +%FT%TZ) assigning $LOFT_OCI_RESERVED_IP ($reserved_ip)"
ocx network public-ip update --public-ip-id "$reserved_id" --private-ip-id "$priv" \
  --wait-for-state ASSIGNED >/dev/null
log "$(date -u +%FT%TZ) assigned: $LOFT_OCI_INSTANCE → $reserved_ip"
log "next: set 'HostName $reserved_ip' for Host $LOFT_OCI_SSH_HOST in ~/.ssh/config and check 'ssh $LOFT_OCI_SSH_HOST true'"
