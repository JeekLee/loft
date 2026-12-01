#!/usr/bin/env bash
# Ensure the two Object Storage buckets in compartment prod (M7 O1):
#   example-uploads  private, Standard, versioning off. M5 uploads; the VM's access is identity.sh.
#   example-backups  private, Standard, versioning off, lifecycle: delete objects older
#                      than LOFT_OCI_BACKUP_RETENTION_DAYS (14), abort multipart uploads > 1 day.
# The lifecycle feature needs the Object Storage service itself to be allowed to delete
# objects: policy example-lifecycle-policy, scoped to the backups bucket.
#
# usage: infra/oci/buckets.sh [--dry-run]
set -euo pipefail
# shellcheck source=infra/oci/lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"

prod=$(compartment_id "$LOFT_OCI_PROD_COMPARTMENT")
region=$(ocx iam region-subscription list --query 'data[?"is-home-region"]|[0]."region-name"' --raw-output)

ensure_bucket() {
  local name=$1 b
  b=$(ocq os bucket get --bucket-name "$name" --query data)
  if [ -z "$b" ]; then
    log "bucket $name: missing → create (private, Standard, versioning off)"
    run ocx os bucket create -c "$prod" --name "$name" --public-access-type NoPublicAccess \
      --storage-tier Standard --versioning Disabled >/dev/null
    return
  fi
  summary=$(jq -r '"access=" + ."public-access-type" + " tier=" + ."storage-tier" + " versioning=" + .versioning' <<<"$b")
  log "bucket $name: already exists ($summary)"
  [ "$(jq -r '."compartment-id"' <<<"$b")" = "$prod" ] || die "bucket $name is not in compartment $LOFT_OCI_PROD_COMPARTMENT"
  [ "$(jq -r '."public-access-type"' <<<"$b")" = NoPublicAccess ] || die "bucket $name is not private"
  [ "$(jq -r '."storage-tier"' <<<"$b")" = Standard ] || die "bucket $name is not Standard tier (drift; fix by hand)"
  [ "$(jq -r '.versioning' <<<"$b")" = Disabled ] || die "bucket $name has versioning on (drift; fix by hand)"
}

ensure_bucket "$LOFT_OCI_UPLOADS_BUCKET"
ensure_bucket "$LOFT_OCI_BACKUPS_BUCKET"

stmt="Allow service objectstorage-$region to manage object-family in compartment $LOFT_OCI_PROD_COMPARTMENT where target.bucket.name='$LOFT_OCI_BACKUPS_BUCKET'"
policy_ensure "$prod" "${LOFT_OCI_LIFECYCLE_POLICY:?Set LOFT_OCI_LIFECYCLE_POLICY}" \
  "Object Storage lifecycle may delete expired objects in $LOFT_OCI_BACKUPS_BUCKET (loft infra/oci)" \
  "$(jq -cn --arg s "$stmt" '[$s]')"

want=$(jq -cn --argjson d "$LOFT_OCI_BACKUP_RETENTION_DAYS" '[
  {name: "delete-after-\($d)-days", action: "DELETE", target: "objects", timeAmount: $d, timeUnit: "DAYS", isEnabled: true},
  {name: "abort-multipart-after-1-day", action: "ABORT", target: "multipart-uploads", timeAmount: 1, timeUnit: "DAYS", isEnabled: true}
]')
have=$(ocq os object-lifecycle-policy get -bn "$LOFT_OCI_BACKUPS_BUCKET" --query 'data.items')
[ -n "$have" ] || have='[]'
norm='map({name, action, target, timeAmount: (.timeAmount // .["time-amount"]), timeUnit: (.timeUnit // .["time-unit"]), isEnabled: (.isEnabled // .["is-enabled"])}) | sort_by(.name)'
if [ "$(jq -cS "$norm" <<<"$have")" = "$(jq -cS "$norm" <<<"$want")" ]; then
  log "lifecycle on $LOFT_OCI_BACKUPS_BUCKET: already exists ($LOFT_OCI_BACKUP_RETENTION_DAYS-day delete, 1-day multipart abort)"
  exit 0
fi
log "lifecycle on $LOFT_OCI_BACKUPS_BUCKET: missing or different → put"
if [ "$DRY_RUN" = 1 ]; then
  log "DRY-RUN would put: $want"
  exit 0
fi
# A just-created service policy takes a little while to propagate; the put is validated
# against it, so retry briefly.
for i in 1 2 3 4 5 6; do
  if err=$(ocx os object-lifecycle-policy put -bn "$LOFT_OCI_BACKUPS_BUCKET" --items "$want" --force 2>&1 >/dev/null); then
    log "lifecycle put"
    exit 0
  fi
  log "lifecycle put failed (attempt $i: $(grep -oE '"code": "[A-Za-z]+"' <<<"$err" | head -1 || true)), waiting for IAM propagation"
  sleep 10
done
die "could not put the lifecycle policy on $LOFT_OCI_BACKUPS_BUCKET"
