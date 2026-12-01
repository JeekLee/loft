#!/usr/bin/env bash
# Ensure example-host's instance identity can write backups and nothing else (M7 R7):
#   dynamic group example-instance-group   matching rule: instance.id = example-host's OCID
#   policy example-instance-group-backups  (compartment prod) objects in example-backups only:
#                                 OBJECT_CREATE, OBJECT_INSPECT, OBJECT_READ
#   policy example-instance-group-uploads  (compartment prod, M5 P3) example-uploads only: objects
#                                 create/overwrite/read/inspect/delete (the server stores and
#                                 removes mp3s and covers) + PAR_MANAGE (object-scoped
#                                 ObjectRead pre-authenticated requests for playback)
# The tenancy uses identity domains; the dynamic group lives in the Default domain (the
# classic `oci iam dynamic-group` API manages that domain), and the policy names it as
# 'Default'/'example-instance-group'.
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
dg_id=$(ocq iam dynamic-group list -c "$tenancy" --all --name "$LOFT_OCI_DYNAMIC_GROUP" --query 'data[0].id' --raw-output)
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
policy_ensure "$prod" "${LOFT_OCI_BACKUPS_POLICY:?Set LOFT_OCI_BACKUPS_POLICY}" \
  "loft: $LOFT_OCI_INSTANCE may create/list/read objects in $LOFT_OCI_BACKUPS_BUCKET only (infra/oci)" \
  "$(jq -cn --arg s "$stmt" '[$s]')"

# M5 P3 / R42: objects, PARs and cheap bucket metadata health. Both statements are pinned to uploads; nothing
# here touches example-backups (above) or any other bucket.
up_objects="Allow dynamic-group '$LOFT_OCI_IDENTITY_DOMAIN'/'$LOFT_OCI_DYNAMIC_GROUP' to manage objects in compartment $LOFT_OCI_PROD_COMPARTMENT where all {target.bucket.name='$LOFT_OCI_UPLOADS_BUCKET', any {request.permission='OBJECT_CREATE', request.permission='OBJECT_OVERWRITE', request.permission='OBJECT_READ', request.permission='OBJECT_INSPECT', request.permission='OBJECT_DELETE'}}"
up_pars="Allow dynamic-group '$LOFT_OCI_IDENTITY_DOMAIN'/'$LOFT_OCI_DYNAMIC_GROUP' to manage buckets in compartment $LOFT_OCI_PROD_COMPARTMENT where all {target.bucket.name='$LOFT_OCI_UPLOADS_BUCKET', any {request.permission='PAR_MANAGE', request.permission='BUCKET_INSPECT'}}"
policy_ensure "$prod" "${LOFT_OCI_UPLOADS_POLICY:?Set LOFT_OCI_UPLOADS_POLICY}" \
  "loft: $LOFT_OCI_INSTANCE may store/read/delete objects, read bucket metadata and manage PARs in $LOFT_OCI_UPLOADS_BUCKET only (infra/oci, M5)" \
  "$(jq -cn --arg a "$up_objects" --arg b "$up_pars" '[$a, $b]')"
