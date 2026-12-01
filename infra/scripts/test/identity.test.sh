#!/usr/bin/env bash
# Run identity.sh against a fake OCI CLI; never use a real profile or make network calls.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export FAKE_OCI_STATE="$work/state" FAKE_OCI_CALLS="$work/calls"
mkdir "$FAKE_OCI_STATE"
cat >"$work/oci" <<'FAKE'
#!/usr/bin/env bash
set -euo pipefail
jq -cn --args '$ARGS.positional' -- "$@" >>"$FAKE_OCI_CALLS"
case "$1 $2 $3" in
  'iam compartment list') echo fake-compartment ;;
  'compute instance list') echo fake-instance ;;
  'iam dynamic-group list') echo fake-group ;;
  'iam dynamic-group get')
    jq -cn '{id: "fake-group", "matching-rule": "instance.id = '\''fake-instance'\''"}' ;;
  'iam policy list')
    shift 3
    while [ "$1" != --name ]; do shift; done
    if [ -f "$FAKE_OCI_STATE/$2" ]; then cat "$FAKE_OCI_STATE/$2"; else echo null; fi ;;
  'iam policy create' | 'iam policy update')
    action="$3"; shift 3
    name= statements= version_seen=0
    while [ "$#" -gt 0 ]; do
      case "$1" in
        --name | --policy-id) name="$2"; shift 2 ;;
        --statements) statements="$2"; shift 2 ;;
        --version-date) [ "$2" = '' ]; version_seen=1; shift 2 ;;
        --force) shift ;;
        *) shift 2 ;;
      esac
    done
    if [ "$action" = update ] && [ "$version_seen" != 1 ]; then
      echo 'If updating either statements or version date, both parameters must be specified.' >&2
      exit 2
    fi
    jq -cn --arg id "$name" --argjson statements "$statements" '{id: $id, statements: $statements}' >"$FAKE_OCI_STATE/$name" ;;
  *) echo "unexpected fake OCI call: $*" >&2; exit 99 ;;
esac
FAKE
chmod +x "$work/oci"
export LOFT_OCI_INSTANCE=example-host LOFT_OCI_SSH_HOST=example-host LOFT_OCI_RESERVED_IP=example-ip
export LOFT_OCI_NSG=example-nsg LOFT_OCI_UPLOADS_BUCKET=example-uploads LOFT_OCI_BACKUPS_BUCKET=example-backups
export LOFT_OCI_DYNAMIC_GROUP=example-instance-group LOFT_OCI_BACKUPS_POLICY=example-instance-group-backups LOFT_OCI_UPLOADS_POLICY=example-instance-group-uploads
export LOFT_DEPLOY_ENV_FILE=/dev/null
export OCI_BIN="$work/oci"

# Both policies already exist with stale statements: exercise the actual identity.sh update path.
for name in example-instance-group-backups example-instance-group-uploads; do
  jq -cn --arg id "$name" '{id: $id, statements: ["stale"]}' >"$FAKE_OCI_STATE/$name"
done
bash "$here/../../oci/identity.sh" >"$work/output"
jq -se '
  [.[] | select(.[0:3] == ["iam", "policy", "update"])] as $updates |
  ($updates | length) == 2 and all($updates[];
    index("--statements") != null and
    index("--version-date") as $i | $i != null and .[$i + 1] == "")
' "$FAKE_OCI_CALLS" >/dev/null
echo 'ok   existing policies update statements with an empty version date'

# The fake stores the requested statements, so a second run must leave both policies alone.
: >"$FAKE_OCI_CALLS"
bash "$here/../../oci/identity.sh" >"$work/output"
jq -se 'all(.[]; .[0:2] != ["iam", "policy"] or .[2] == "list")' "$FAKE_OCI_CALLS" >/dev/null
echo 'ok   matching policies are unchanged'

rm "$FAKE_OCI_STATE/example-instance-group-uploads"
: >"$FAKE_OCI_CALLS"
bash "$here/../../oci/identity.sh" >"$work/output"
jq -se '[.[] | select(.[0:3] == ["iam", "policy", "create"])] | length == 1' "$FAKE_OCI_CALLS" >/dev/null
echo 'ok   missing policy still uses create'
echo 'identity: all checks passed'
