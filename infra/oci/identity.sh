#!/usr/bin/env bash
# Ensure prod-app-01's instance identity can write backups and nothing else (M7 R7):
#   dynamic group loft-prod-app   matching rule: instance.id = prod-app-01's OCID
#   policy loft-prod-app-backups  (compartment prod) objects in loft-backups-prod only:
#                                 OBJECT_CREATE, OBJECT_INSPECT, OBJECT_READ
# The tenancy uses identity domains; the dynamic group lives in the Default domain (the
# classic `oci iam dynamic-group` API manages that domain), and the policy names it as
# 'Default'/'loft-prod-app'.
#
# usage: infra/oci/identity.sh [--dry-run]
set -euo pipefail
# shellcheck source=infra/oci/lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"

tenancy=$(tenancy_id)
prod=$(compartment_id "$LOFT_OCI_PROD_COMPARTMENT")
inst=$(instance_id)
rule="instance.id = '$inst'"

# `list` leaves matching-rule empty; read the group itself.
dg_id=$(ocx iam dynamic-group list -c "$tenancy" --all --name "$LOFT_OCI_DYNAMIC_GROUP" --query 'data[0].id' --raw-output 2>/dev/null || true)
dg=
if [ -n "$dg_id" ] && [ "$dg_id" != null ]; then
  dg=$(ocx iam dynamic-group get --dynamic-group-id "$dg_id" --query data)
fi
if [ -z "$dg" ] || [ "$dg" = null ]; then
  log "dynamic group $LOFT_OCI_DYNAMIC_GROUP: missing → create ($rule)"
  run ocx iam dynamic-group create --name "$LOFT_OCI_DYNAMIC_GROUP" \
    --description "loft: $LOFT_OCI_INSTANCE instance principal (infra/oci)" \
    --matching-rule "$rule" --wait-for-state ACTIVE >/dev/null
elif [ "$(jq -r '."matching-rule"' <<<"$dg")" = "$rule" ]; then
  log "dynamic group $LOFT_OCI_DYNAMIC_GROUP: already exists ($rule)"
else
  log "dynamic group $LOFT_OCI_DYNAMIC_GROUP: matching rule differs → update"
  log "  current:  $(jq -r '."matching-rule"' <<<"$dg")"
  run ocx iam dynamic-group update --dynamic-group-id "$(jq -r .id <<<"$dg")" \
    --matching-rule "$rule" --force >/dev/null
fi

stmt="Allow dynamic-group '$LOFT_OCI_IDENTITY_DOMAIN'/'$LOFT_OCI_DYNAMIC_GROUP' to manage objects in compartment $LOFT_OCI_PROD_COMPARTMENT where all {target.bucket.name='$LOFT_OCI_BACKUPS_BUCKET', any {request.permission='OBJECT_CREATE', request.permission='OBJECT_INSPECT', request.permission='OBJECT_READ'}}"
policy_ensure "$prod" loft-prod-app-backups \
  "loft: $LOFT_OCI_INSTANCE may create/list/read objects in $LOFT_OCI_BACKUPS_BUCKET only (infra/oci)" \
  "$(jq -cn --arg s "$stmt" '[$s]')"
