#!/usr/bin/env bash
# Prove the VM's instance principal can put/list/get/head in loft-backups-prod but not delete
# there (M7 R7), and can put/overwrite/get/head/delete objects and create/list/delete an
# object-scoped ObjectRead PAR in loft-uploads-prod (M5 P3). Runs a pinned oci-cli container on
# the VM (host network, for the instance metadata endpoint; nothing installed on the host),
# then deletes the backups test object with the caller's own credentials (the VM is not
# allowed to delete there).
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
expect denied "delete $B/$OBJ (no delete grant)" o os object delete -bn "$B" --name "$OBJ" --force
# uploads bucket (M5 P3): what OciObjectStore does
expect ok     "put  $U/$OBJ"  oi os object put -bn "$U" --name "$OBJ" --file /dev/stdin --no-multipart --force <<<"loft uploads check"
expect ok     "overwrite $U/$OBJ" oi os object put -bn "$U" --name "$OBJ" --file /dev/stdin --no-multipart --force <<<"loft uploads check 2"
expect ok     "head $U/$OBJ"  o os object head -bn "$U" --name "$OBJ"
exp=$(date -u -d "+10 min" +%Y-%m-%dT%H:%M:%SZ)
par=$(o os preauth-request create -bn "$U" --name loft-media-verify --access-type ObjectRead --object-name "$OBJ" --time-expires "$exp" 2>&1); rc=$?
if [ $rc = 0 ]; then echo "PASS allowed: create ObjectRead PAR on $U/$OBJ"; else echo "FAIL (ok expected, rc=$rc): create PAR"; echo "$par" | tail -5; fail=1; fi
par_id=$(sed -n "s/^ *\"id\": \"\(.*\)\",\{0,1\}$/\1/p" <<<"$par" | head -1)
expect ok     "list PARs $U"  o os preauth-request list -bn "$U" --query "data[].name"
if [ -n "$par_id" ]; then
  expect ok "delete PAR on $U" o os preauth-request delete -bn "$U" --par-id "$par_id" --force
else
  echo "FAIL: delete PAR on $U (no PAR id to delete: the create failed or its id could not be read)"; fail=1
fi
expect ok     "delete $U/$OBJ" o os object delete -bn "$U" --name "$OBJ" --force
echo "checks done: 12"
exit $fail
'

log "instance-principal checks on $LOFT_OCI_SSH_HOST (image $IMAGE)"
rc=0
# The script travels as an argument, not on stdin: the container calls read stdin.
# shellcheck disable=SC2029
out=$(ssh -o BatchMode=yes "$LOFT_OCI_SSH_HOST" \
  "bash -c $(printf %q "$remote") verify '$IMAGE' '$obj' '$LOFT_OCI_BACKUPS_BUCKET' '$LOFT_OCI_UPLOADS_BUCKET'") || rc=$?
printf '%s\n' "$out"
grep -qx 'checks done: 12' <<<"$out" || { log "the remote checks did not all run"; rc=1; }

if [ -n "$(ocq os object head -bn "$LOFT_OCI_BACKUPS_BUCKET" --name "$obj")" ]; then
  ocx os object delete -bn "$LOFT_OCI_BACKUPS_BUCKET" --name "$obj" --force
  log "deleted test object $obj with the caller's credentials"
fi
if [ -n "$(ocq os object head -bn "$LOFT_OCI_UPLOADS_BUCKET" --name "$obj")" ]; then
  ocx os object delete -bn "$LOFT_OCI_UPLOADS_BUCKET" --name "$obj" --force
  die "the VM did not delete its test object in $LOFT_OCI_UPLOADS_BUCKET (deleted it with the caller's credentials)"
fi
left=$(ocx os preauth-request list -bn "$LOFT_OCI_UPLOADS_BUCKET" --all --query "data[?name=='loft-media-verify'].id" | jq -r '.[]?' || true)
for id in $left; do
  ocx os preauth-request delete -bn "$LOFT_OCI_UPLOADS_BUCKET" --par-id "$id" --force
  log "deleted leftover verify PAR with the caller's credentials"; rc=1
done
[ "$rc" = 0 ] || die "instance-principal verification failed"
log "ok"
