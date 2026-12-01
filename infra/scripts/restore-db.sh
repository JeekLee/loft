#!/usr/bin/env bash
# Restore a Loft database backup (runs on the VM, /opt/loft/scripts/restore-db.sh). Used for the restore drill
# and for the cutover (docs/runbooks/db-backup-restore.md).
#
#   restore-db.sh [--object postgres/loft-….dump.zst | --file PATH] [--target throwaway|loft] [--keep] [--compare]
#
#   source   default: the newest postgres/ object in the bucket (instance principal auth, Ruling R7).
#            --file restores a local dump instead (e.g. /opt/loft/backups/loft-….dump.zst).
#   target   throwaway (default): a fresh postgres:17 container with no network and no ports, removed at the end
#            unless --keep. loft: the `loft` project's postgres (the live database). Refused while the loft
#            server container is running; the dump is restored with --clean --if-exists in one transaction.
#   --compare  print the row counts of every table in the restored database next to the live `loft` database
#            and exit non-zero when they differ (the drill). loft.spring_session* is left out: daily backups
#            carry no session rows (backup-db.sh).
set -euo pipefail
# shellcheck source=infra/scripts/lib/operational-env.sh
. "$(dirname "$0")/lib/operational-env.sh"

namespace="${LOFT_BACKUP_NAMESPACE-}"
region="${LOFT_BACKUP_REGION:-ap-chuncheon-1}"
bucket="${LOFT_BACKUP_BUCKET-}"
work_dir="${LOFT_RESTORE_DIR:-/opt/loft/backups/restore}"
oci_image="ghcr.io/oracle/oci-cli:20261021@sha256:36e59064541e0caefc5ede31f487868e103a2937a03f49aa6bc2b114ac29074c"
pg_image="postgres:17"

die() {
  echo "restore-db: $*" >&2
  exit 1
}
usage() {
  sed -n '2,16p' "$0" | sed 's/^# \{0,1\}//'
  exit 2
}

object="" file="" target=throwaway keep=0 compare=0
while [ $# -gt 0 ]; do
  case "$1" in
    --object) object="${2:?}"; shift 2 ;;
    --file) file="${2:?}"; shift 2 ;;
    --target) target="${2:?}"; shift 2 ;;
    --keep) keep=1; shift ;;
    --compare) compare=1; shift ;;
    -h | --help) usage ;;
    *) die "unknown argument: $1 (see --help)" ;;
  esac
done
[ -z "$object" ] || [ -z "$file" ] || die "--object and --file are exclusive"
case "$target" in throwaway | loft) ;; *) die "--target is throwaway or loft" ;; esac

if [ -z "$file" ]; then
  : "${LOFT_BACKUP_NAMESPACE:?Set LOFT_BACKUP_NAMESPACE}" "${LOFT_BACKUP_BUCKET:?Set LOFT_BACKUP_BUCKET}"
fi

oci() { docker run --rm "$oci_image" --auth instance_principal --region "$region" "$@"; }
loft_container() {
  docker ps -q --filter label=com.docker.compose.project=loft --filter "label=com.docker.compose.service=$1"
}

umask 077
install -d -m 0700 "$work_dir"
cleanup_files=()
cleanup_container=""
# shellcheck disable=SC2317 # called from the EXIT trap
cleanup() {
  [ ${#cleanup_files[@]} = 0 ] || rm -f "${cleanup_files[@]}"
  [ -z "$cleanup_container" ] || docker rm -f "$cleanup_container" >/dev/null 2>&1 || true
}
trap cleanup EXIT

# --- Source ---
if [ -z "$file" ]; then
  if [ -z "$object" ]; then
    object="$(oci os object list --namespace "$namespace" --bucket-name "$bucket" --prefix postgres/loft- --all \
      --fields name --query 'data[].name' --raw-output | tr -d '[]",' | awk 'NF { print $1 }' | sort | tail -n 1)" \
      || die "cannot list $bucket"
    [ -n "$object" ] || die "no postgres/loft-* objects in $bucket"
    echo "restore-db: newest object: $object"
  fi
  file="$work_dir/$(basename "$object")"
  cleanup_files+=("$file")
  oci os object get --namespace "$namespace" --bucket-name "$bucket" --name "$object" --file - >"$file" \
    || die "download of $object failed"
  echo "restore-db: downloaded $object ($(stat -c %s "$file") bytes)"
fi
[ -r "$file" ] || die "cannot read $file"
zstd -q -t "$file" || die "$file does not verify (zstd -t)"

# --- Target ---
if [ "$target" = throwaway ]; then
  name="loft-restore-$(date -u +%Y%m%dT%H%M%SZ)"
  docker run -d --name "$name" --network none -e POSTGRES_USER=loft -e POSTGRES_DB=loft \
    -e POSTGRES_HOST_AUTH_METHOD=trust "$pg_image" >/dev/null
  [ "$keep" = 1 ] || cleanup_container="$name"
  container="$name"
  for _ in $(seq 1 60); do
    # The entrypoint restarts postgres after initdb; wait for the final server (TCP inside the container).
    docker exec "$container" pg_isready -q -h 127.0.0.1 -U loft -d loft && break
    sleep 1
  done
  docker exec "$container" pg_isready -q -h 127.0.0.1 -U loft -d loft || die "throwaway postgres did not start"
  echo "restore-db: restoring into throwaway container $container"
  restore_flags=(--no-owner --no-acl --exit-on-error)
else
  container="$(loft_container postgres)"
  [ -n "$container" ] || die "no running postgres container in compose project loft"
  [ -z "$(loft_container server)" ] || die "the loft server is running; stop it first (docker compose -p loft … stop server)"
  echo "restore-db: restoring into the LIVE loft database (container $container)"
  restore_flags=(--clean --if-exists --no-owner --no-acl --single-transaction --exit-on-error)
fi

zstd -q -dc "$file" | docker exec -i "$container" sh -c \
  "exec pg_restore -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" ${restore_flags[*]}" \
  || die "pg_restore failed"
echo "restore-db: restore finished"

# Row counts of every base table (exact count(*)), as "schema.table count" lines.
counts() {
  docker exec -i "$1" sh -c 'exec psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -X -q -t -A -F " " -v ON_ERROR_STOP=1' <<'SQL'
select format('select %L, count(*) from %I.%I', table_schema || '.' || table_name, table_schema, table_name)
from information_schema.tables
where table_type = 'BASE TABLE' and table_schema not in ('pg_catalog', 'information_schema')
order by 1
\gexec
SQL
}

restored="$(counts "$container")"
echo "restore-db: row counts in the restored database:"
while read -r line; do echo "  $line"; done <<<"$restored"

if [ "$compare" = 1 ]; then
  live_container="$(loft_container postgres)"
  [ -n "$live_container" ] || die "--compare needs the running loft postgres"
  [ "$live_container" != "$container" ] || die "--compare needs --target throwaway"
  # Daily backups leave out Spring Session rows (backup-db.sh), so the session tables are not compared.
  live="$(counts "$live_container" | { grep -v '^loft\.spring_session' || true; })"
  restored="$(grep -v '^loft\.spring_session' <<<"$restored" || true)"
  echo "restore-db: compare skips loft.spring_session* (daily backups carry no session rows)"
  if diff <(echo "$live") <(echo "$restored") >/dev/null; then
    echo "restore-db: compare: all $(wc -l <<<"$live") tables match the live database"
  else
    echo "restore-db: compare: MISMATCH (live < > restored):" >&2
    diff <(echo "$live") <(echo "$restored") >&2 || true
    exit 1
  fi
fi
[ "$keep" = 1 ] && [ "$target" = throwaway ] && echo "restore-db: kept $container (docker rm -f $container)"
exit 0
