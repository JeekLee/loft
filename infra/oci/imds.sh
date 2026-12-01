#!/usr/bin/env bash
# Ensure example-host serves only IMDSv2 (instance option areLegacyImdsEndpointsDisabled=true; M7 final review I1).
# Legacy IMDSv1 (/opc/v1/...) answers without the `Authorization: Bearer Oracle` header, so a GET-only SSRF in any
# web-facing process on the VM (loft, the predecessor project) could fetch the instance-principal certificate and read the backups
# (TD-008). Current OCI SDKs and CLIs, including the pinned oci-cli image of backup-db.sh, use v2.
# The change needs no reboot and is undone with the same call set to false (infra/oci/README.md).
# It changes the VM that the predecessor project shares, so it needs --yes; without it the script only reports (as --dry-run).
# apply.sh passes --yes only with `apply.sh --with-imds --yes`.
#
# usage: infra/oci/imds.sh [--dry-run] [--yes]
set -euo pipefail
# shellcheck source=infra/oci/lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"
# shellcheck disable=SC2153 # ASSUME_YES is set by parse_common_args (lib.sh)
if [ "$ASSUME_YES" != 1 ] && [ "$DRY_RUN" != 1 ]; then
  log "no --yes: reporting only (changing the shared VM's instance options needs --yes)"
  DRY_RUN=1
fi

inst=$(instance_id)
current=$(ocx compute instance get --instance-id "$inst" \
  --query 'data."instance-options"."are-legacy-imds-endpoints-disabled"' --raw-output)
case "$current" in
  true)
    log "already exists: $LOFT_OCI_INSTANCE legacy IMDS endpoints disabled (IMDSv2 only)"
    exit 0
    ;;
  false | null | "")
    log "$LOFT_OCI_INSTANCE legacy IMDSv1 endpoints are ENABLED (are-legacy-imds-endpoints-disabled=${current:-unset}) → disable"
    ;;
  *) die "unexpected are-legacy-imds-endpoints-disabled value: $current" ;;
esac

run ocx compute instance update --instance-id "$inst" \
  --instance-options '{"areLegacyImdsEndpointsDisabled": true}' --force >/dev/null
if [ "$DRY_RUN" = 1 ]; then exit 0; fi

after=$(ocx compute instance get --instance-id "$inst" \
  --query 'data."instance-options"."are-legacy-imds-endpoints-disabled"' --raw-output)
[ "$after" = true ] || die "$LOFT_OCI_INSTANCE still reports are-legacy-imds-endpoints-disabled=$after"
log "$LOFT_OCI_INSTANCE: legacy IMDS endpoints disabled. Verify on the VM: /opc/v1/instance/ → 404, /opc/v2/instance/ with the header → 200"
