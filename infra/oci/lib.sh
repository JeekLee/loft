# shellcheck shell=bash
# Shared helpers for infra/oci/*.sh. Source it; do not run it.
#
# Everything is looked up by name (compartments, the VM, the NSG, buckets), so the scripts
# hold no OCIDs and no secrets. The OCI CLI uses the caller's own profile (~/.oci/config,
# DEFAULT unless OCI_CLI_PROFILE says otherwise).

set -euo pipefail
# shellcheck source=infra/scripts/lib/operational-env.sh
. "$(dirname "${BASH_SOURCE[0]}")/../scripts/lib/operational-env.sh"
# A failed $(…) inside a function must stop the script, not read as an empty answer.
shopt -s inherit_errexit

# --- names (the only "configuration"; see infra/oci/README.md) -------------------------
LOFT_OCI_PROD_COMPARTMENT=${LOFT_OCI_PROD_COMPARTMENT:-prod}
LOFT_OCI_SHARED_COMPARTMENT=${LOFT_OCI_SHARED_COMPARTMENT:-shared}
LOFT_OCI_INSTANCE=${LOFT_OCI_INSTANCE:?Set LOFT_OCI_INSTANCE in infra/.env.prod or the environment}
LOFT_OCI_SSH_HOST=${LOFT_OCI_SSH_HOST:?Set LOFT_OCI_SSH_HOST in infra/.env.prod or the environment}
LOFT_OCI_RESERVED_IP=${LOFT_OCI_RESERVED_IP:?Set LOFT_OCI_RESERVED_IP in infra/.env.prod or the environment}
LOFT_OCI_NSG=${LOFT_OCI_NSG:?Set LOFT_OCI_NSG in infra/.env.prod or the environment}
LOFT_OCI_UPLOADS_BUCKET=${LOFT_OCI_UPLOADS_BUCKET:?Set LOFT_OCI_UPLOADS_BUCKET in infra/.env.prod or the environment}
LOFT_OCI_BACKUPS_BUCKET=${LOFT_OCI_BACKUPS_BUCKET:?Set LOFT_OCI_BACKUPS_BUCKET in infra/.env.prod or the environment}
LOFT_OCI_BACKUP_RETENTION_DAYS=${LOFT_OCI_BACKUP_RETENTION_DAYS:-14}
LOFT_OCI_DYNAMIC_GROUP=${LOFT_OCI_DYNAMIC_GROUP:?Set LOFT_OCI_DYNAMIC_GROUP in infra/.env.prod or the environment}
# Identity-domain tenancy: dynamic groups live in the Default domain and policies must
# name them as '<domain>'/'<group>'.
LOFT_OCI_IDENTITY_DOMAIN=${LOFT_OCI_IDENTITY_DOMAIN:-Default}

DRY_RUN=0
ASSUME_YES=0

usage_common() {
  cat <<'EOF'
  --dry-run   print the current state and what would change; change nothing
  --yes       public-ip.sh: allow the disruptive ephemeral → reserved IP swap; imds.sh: apply the change
  -h|--help   this help
EOF
}

# shellcheck disable=SC2034  # ASSUME_YES is read by public-ip.sh and imds.sh
parse_common_args() {
  while [ "$#" -gt 0 ]; do
    case "$1" in
      --dry-run) DRY_RUN=1 ;;
      --yes) ASSUME_YES=1 ;;
      -h | --help)
        echo "usage: $(basename "$0") [--dry-run] [--yes]"
        usage_common
        exit 0
        ;;
      *)
        echo "unknown argument: $1" >&2
        exit 2
        ;;
    esac
    shift
  done
}

log() { printf '[%s] %s\n' "$(basename "$0" .sh)" "$*"; }
die() {
  printf '[%s] ERROR: %s\n' "$(basename "$0" .sh)" "$*" >&2
  exit 1
}

# ocx: the OCI CLI. `oci` on PATH, else ~/bin/oci.
OCI_BIN=${OCI_BIN:-$(command -v oci || true)}
[ -n "$OCI_BIN" ] || OCI_BIN="$HOME/bin/oci"
[ -x "$OCI_BIN" ] || die "OCI CLI not found (set OCI_BIN or put oci on PATH)"
command -v jq >/dev/null || die "jq is required"
ocx() { "$OCI_BIN" "$@"; }

# ocq: a read where "not found" is an answer, not an error. Success → its output;
# 404 / NotAuthorizedOrNotFound (OCI hides missing permission as 404) → empty output;
# anything else (auth, network, throttling, bad arguments) → print the error and fail, so a
# broken call never reads as "missing → create".
ocq() {
  local out rc=0 errf
  errf=$(mktemp)
  out=$(ocx "$@" 2>"$errf") || rc=$?
  if [ "$rc" = 0 ]; then
    rm -f "$errf"
    [ -z "$out" ] || printf '%s\n' "$out"
    return 0
  fi
  if grep -qE '"status": 404|NotAuthorizedOrNotFound' "$errf"; then
    rm -f "$errf"
    return 0
  fi
  cat "$errf" >&2
  rm -f "$errf"
  die "OCI call failed (rc=$rc): oci $*"
}

# run: execute a mutating command, or only print it under --dry-run.
run() {
  if [ "$DRY_RUN" = 1 ]; then
    log "DRY-RUN would run: $*" >&2
  else
    "$@"
  fi
}

# --- lookups ---------------------------------------------------------------------------
tenancy_id() {
  # The root compartment is every top-level compartment's parent.
  ocx iam compartment list --query 'data[0]."compartment-id"' --raw-output
}

compartment_id() {
  local name=$1 id
  id=$(ocq iam compartment list --all --lifecycle-state ACTIVE --name "$name" \
    --query 'data[0].id' --raw-output)
  if [ -z "$id" ] || [ "$id" = null ]; then die "compartment '$name' not found"; fi
  printf '%s\n' "$id"
}

instance_id() {
  local comp id
  comp=$(compartment_id "$LOFT_OCI_PROD_COMPARTMENT")
  id=$(ocq compute instance list -c "$comp" \
    --display-name "$LOFT_OCI_INSTANCE" --lifecycle-state RUNNING \
    --query 'data[0].id' --raw-output)
  if [ -z "$id" ] || [ "$id" = null ]; then die "running instance '$LOFT_OCI_INSTANCE' not found"; fi
  printf '%s\n' "$id"
}

primary_vnic_id() {
  local inst=$1 c
  c=$(compartment_id "$LOFT_OCI_PROD_COMPARTMENT")
  # shellcheck disable=SC2016  # JMESPath literal, not shell
  ocx compute vnic-attachment list -c "$c" --instance-id "$inst" --all \
    --query 'data[?"lifecycle-state"==`ATTACHED`]."vnic-id"' | jq -r '.[]' |
    while read -r v; do
      if [ "$(ocx network vnic get --vnic-id "$v" --query 'data."is-primary"' --raw-output)" = true ]; then
        printf '%s\n' "$v"
        break
      fi
    done
}

primary_private_ip_id() {
  ocx network private-ip list --vnic-id "$1" --all \
    --query 'data[?"is-primary"]|[0].id' --raw-output
}

nsg_id() {
  local comp id
  comp=$(compartment_id "$LOFT_OCI_SHARED_COMPARTMENT")
  id=$(ocq network nsg list -c "$comp" --all \
    --display-name "$LOFT_OCI_NSG" --query 'data[0].id' --raw-output)
  if [ -z "$id" ] || [ "$id" = null ]; then die "NSG '$LOFT_OCI_NSG' not found"; fi
  printf '%s\n' "$id"
}

# policy_ensure <compartment-ocid> <name> <description> <statements-json-array>
# Creates the policy, or updates its statements when they differ. Idempotent.
policy_ensure() {
  local comp=$1 name=$2 desc=$3 statements=$4 existing current
  existing=$(ocq iam policy list -c "$comp" --all --name "$name" --query 'data[0]')
  if [ -z "$existing" ] || [ "$existing" = null ]; then
    log "policy $name: missing → create"
    run ocx iam policy create -c "$comp" --name "$name" --description "$desc" \
      --statements "$statements" --wait-for-state ACTIVE >/dev/null
    return
  fi
  current=$(jq -c '.statements' <<<"$existing")
  if [ "$(jq -cS 'map(ascii_downcase)|sort' <<<"$current")" = "$(jq -cS 'map(ascii_downcase)|sort' <<<"$statements")" ]; then
    log "policy $name: already exists with the expected statements"
  else
    log "policy $name: statements differ → update"
    log "  current:  $current"
    log "  expected: $statements"
    run ocx iam policy update --policy-id "$(jq -r .id <<<"$existing")" \
      --statements "$statements" --version-date "" --force >/dev/null
  fi
}
