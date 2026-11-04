#!/usr/bin/env bash
# Prove the VM's instance principal can put/list/get/head in loft-backups-prod and is denied on
# loft-uploads-prod (M7 R7). Runs a pinned oci-cli container on the VM (host network, for the
# instance metadata endpoint; nothing installed on the host), then deletes the test object
# with the caller's own credentials (the VM is not allowed to delete).
#
# usage: infra/oci/verify-instance-principal.sh
set -euo pipefail
# shellcheck source=infra/oci/lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"

# ghcr.io/oracle/oci-cli:20261021 (multi-arch index; arm64 for the A1 VM)
IMAGE=ghcr.io/oracle/oci-cli@sha256:36e59064541e0caefc5ede31f487868e103a2937a03f49aa6bc2b114ac29074c
obj="verify/instance-principal-$(date -u +%Y%m%dT%H%M%SZ).txt"

# shellcheck disable=SC2016  # expanded on the VM
remote='
set -uo pipefail
IMAGE=$1 OBJ=$2 B=$3 U=$4
o() { docker run --rm --network host -e OCI_CLI_AUTH=instance_principal "$IMAGE" "$@" </dev/null; }
oi() { docker run --rm -i --network host -e OCI_CLI_AUTH=instance_principal "$IMAGE" "$@"; }
fail=0
expect() { # expect ok|denied <label> <cmd...>
  local want=$1 label=$2; shift 2
  out=$("$@" 2>&1); rc=$?
  if [ "$want" = ok ] && [ $rc = 0 ]; then echo "PASS allowed: $label"
  elif [ "$want" = denied ] && [ $rc != 0 ] && grep -qE "NotAuthorizedOrNotFound|NotAuthorized|BucketNotFound|\"status\": 40[34]" <<<"$out"; then
    echo "PASS denied: $label ($(grep -oE "\"code\": \"[A-Za-z]+\"" <<<"$out" | head -1))"
  else echo "FAIL ($want expected, rc=$rc): $label"; echo "$out" | tail -5; fail=1; fi
}
docker pull -q "$IMAGE" >/dev/null
expect ok     "put  $B/$OBJ"  oi os object put -bn "$B" --name "$OBJ" --file /dev/stdin --force <<<"loft instance principal check"
expect ok     "list $B"       o os object list -bn "$B" --prefix verify/ --query "data[].name"
expect ok     "get  $B/$OBJ"  o os object get -bn "$B" --name "$OBJ" --file -
expect ok     "head $B/$OBJ"  o os object head -bn "$B" --name "$OBJ"
expect denied "put  $U/$OBJ"  oi os object put -bn "$U" --name "$OBJ" --file /dev/stdin --force <<<"must be denied"
expect denied "list $U"       o os object list -bn "$U"
expect denied "delete $B/$OBJ (no delete grant)" o os object delete -bn "$B" --name "$OBJ" --force
echo "checks done: 7"
exit $fail
'

log "instance-principal checks on $LOFT_OCI_SSH_HOST (image $IMAGE)"
rc=0
# The script travels as an argument, not on stdin: the container calls read stdin.
# shellcheck disable=SC2029
out=$(ssh -o BatchMode=yes "$LOFT_OCI_SSH_HOST" \
  "bash -c $(printf %q "$remote") verify '$IMAGE' '$obj' '$LOFT_OCI_BACKUPS_BUCKET' '$LOFT_OCI_UPLOADS_BUCKET'") || rc=$?
printf '%s\n' "$out"
grep -qx 'checks done: 7' <<<"$out" || { log "the remote checks did not all run"; rc=1; }

if ocx os object head -bn "$LOFT_OCI_BACKUPS_BUCKET" --name "$obj" >/dev/null 2>&1; then
  ocx os object delete -bn "$LOFT_OCI_BACKUPS_BUCKET" --name "$obj" --force
  log "deleted test object $obj with the caller's credentials"
fi
if ocx os object head -bn "$LOFT_OCI_UPLOADS_BUCKET" --name "$obj" >/dev/null 2>&1; then
  ocx os object delete -bn "$LOFT_OCI_UPLOADS_BUCKET" --name "$obj" --force
  die "test object reached $LOFT_OCI_UPLOADS_BUCKET (deleted it); the deny check failed"
fi
[ "$rc" = 0 ] || die "instance-principal verification failed"
log "ok"
