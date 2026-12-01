#!/usr/bin/env bash
# Daily Loft database backup (runs on the VM from loft-db-backup.service; deploy.sh ships it to /opt/loft).
#   pg_dump -Fc (without Spring Session rows) from the `loft` compose project's postgres -> zstd -> checked (zstd -t, pg_restore --list) ->
#   uploaded to Object Storage as postgres/loft-<UTC timestamp>.dump.zst.
# Auth: OCI instance principal (Ruling R7): no keys on disk. The bucket keeps objects 14 days (lifecycle rule).
# Only the newest dump stays in /opt/loft/backups (0600); a failed run leaves no partial file and exits non-zero
# (systemd marks the unit failed; see `journalctl -u loft-db-backup`).
#   LOFT_BACKUP_SKIP_UPLOAD=1 makes a local dump only (testing).
set -euo pipefail
# shellcheck source=infra/scripts/lib/operational-env.sh
. "$(dirname "$0")/lib/operational-env.sh"

namespace="${LOFT_BACKUP_NAMESPACE-}"
region="${LOFT_BACKUP_REGION:-ap-chuncheon-1}"
bucket="${LOFT_BACKUP_BUCKET-}"
backup_dir="${LOFT_BACKUP_DIR:-/opt/loft/backups}"
# Pinned by digest (multi-arch index; arm64 included).
oci_image="ghcr.io/oracle/oci-cli:20261021@sha256:36e59064541e0caefc5ede31f487868e103a2937a03f49aa6bc2b114ac29074c"

die() {
  echo "backup-db: $*" >&2
  exit 1
}

if [ "${LOFT_BACKUP_SKIP_UPLOAD:-0}" != 1 ]; then
  : "${LOFT_BACKUP_NAMESPACE:?Set LOFT_BACKUP_NAMESPACE}" "${LOFT_BACKUP_BUCKET:?Set LOFT_BACKUP_BUCKET}"
fi

container="$(docker ps -q --filter label=com.docker.compose.project=loft --filter label=com.docker.compose.service=postgres)"
[ -n "$container" ] || die "no running postgres container in compose project loft"
[ "$(wc -l <<<"$container")" = 1 ] || die "more than one postgres container in project loft"

umask 077
install -d -m 0700 "$backup_dir"
# A run killed by the timeout or a stop can leave a partial file under its own name.
find "$backup_dir" -maxdepth 1 -name '.loft-*.partial' -delete
ts="$(date -u +%Y%m%dT%H%M%SZ)"
name="loft-$ts.dump.zst"
partial="$backup_dir/.$name.partial"
trap 'rm -f "$partial"' EXIT

# The container's own POSTGRES_USER/POSTGRES_DB: no credentials needed here (local socket, trust).
# Spring Session rows are left out (their schema stays): the session id is the cookie value, so a dump that holds
# them is a login as every signed-in user for 14 days. A restore simply makes everyone log in again. The cutover
# (cutover-db.sh) dumps separately and keeps sessions.
docker exec "$container" sh -c \
  'exec pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc --exclude-table-data="loft.spring_session*"' \
  | zstd -q -T0 -10 >"$partial"
zstd -q -t "$partial" || die "compressed dump does not verify"
# pipefail: a failing zstd or pg_restore fails this line; only grep's "no match" is tolerated.
entries="$(zstd -q -dc "$partial" | docker exec -i "$container" pg_restore --list | { grep -c '^[0-9]' || true; })" \
  || die "pg_restore --list cannot read the dump"
[ "$entries" -gt 0 ] || die "dump has no entries (pg_restore --list)"
mv -f "$partial" "$backup_dir/$name"
trap - EXIT
size="$(stat -c %s "$backup_dir/$name")"
echo "backup-db: $backup_dir/$name ($size bytes, $entries TOC entries)"

# Keep only the newest local dump.
find "$backup_dir" -maxdepth 1 -name 'loft-*.dump.zst' ! -name "$name" -delete

if [ "${LOFT_BACKUP_SKIP_UPLOAD:-0}" = 1 ]; then
  echo "backup-db: LOFT_BACKUP_SKIP_UPLOAD=1, not uploading"
  exit 0
fi

# One PUT of the file (read-only mount, run as the file's owner): the VM's policy grants object create/inspect/read
# only, and the CLI's multipart upload (used for stdin) is refused under it.
docker run --rm --user "$(id -u):$(id -g)" -e HOME=/tmp -v "$backup_dir:/backups:ro" "$oci_image" \
  os object put --auth instance_principal --region "$region" --namespace "$namespace" --bucket-name "$bucket" \
  --name "postgres/$name" --file "/backups/$name" --no-multipart --no-overwrite --content-type application/zstd \
  >/dev/null \
  || die "upload of postgres/$name to $bucket failed"
uploaded="$(docker run --rm "$oci_image" os object head --auth instance_principal --region "$region" \
  --namespace "$namespace" --bucket-name "$bucket" --name "postgres/$name" | tr -d '\r' \
  | sed -n 's/^ *"content-length": *"\{0,1\}\([0-9]*\)"\{0,1\},\{0,1\}$/\1/p')" \
  || die "cannot read back postgres/$name"
[ "$uploaded" = "$size" ] || die "uploaded postgres/$name is ${uploaded:-?} bytes, local dump is $size"
echo "backup-db: uploaded oci://$bucket@$namespace/postgres/$name"
