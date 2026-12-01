#!/usr/bin/env bash
# Move the Loft database from the home host to the OCI VM (M7 cutover, docs/runbooks/cutover-oci.md).
# Runs on the HOME host (where the home `loft` compose project runs), talks to the VM over ssh.
#
#   cutover-db.sh plan              read-only: what would happen, the checks, row counts on both sides (default)
#   cutover-db.sh compare           read-only: row counts of every table, home vs VM; non-zero on mismatch
#   cutover-db.sh drill             home pg_dump -Fc -> throwaway local postgres:17 (no network) -> compare row
#                                   counts -> remove it. Reads the home DB only; the VM is not contacted.
#   cutover-db.sh wipe-vm --yes     remove the VM's postgres/server/web containers and its postgres volume
#   cutover-db.sh run --yes         home pg_dump -Fc -> ship to the VM -> wipe the VM DB -> fresh postgres ->
#                                   pg_restore -> compare row counts (non-zero on mismatch)
#
# Guards: `wipe-vm` and `run` refuse when the VM has /opt/loft/state/tunnel-armed (after cutover the VM DB is
# the live one; Ruling R2). `run` refuses while the home server or web is running (the dump must be final) and
# when the VM postgres was initialised with a different user/password/db than the home one (compared by hash,
# never printed). The home DB is only read (pg_dump), never changed.
#
# Environment (defaults are production; the overrides exist for the local test, never for the cutover):
#   LOFT_CUTOVER_HOST          ssh alias of the VM (default example-host). `local` = run "VM" commands on this host.
#   LOFT_CUTOVER_HOME_PROJECT  compose project of the home stack (default loft)
#   LOFT_CUTOVER_VM_PROJECT    compose project on the VM (default loft)
#   LOFT_CUTOVER_VM_DIR        deploy dir on the VM (default /opt/loft)
#   LOFT_CUTOVER_DUMP_DIR      where the home dump is kept on this host (default ~/loft-cutover, 0700)
set -euo pipefail
# shellcheck source=infra/scripts/lib/operational-env.sh
. "$(dirname "$0")/lib/operational-env.sh"

die() {
  echo "cutover-db: $*" >&2
  exit 1
}
note() { echo "cutover-db: $*"; }
usage() {
  sed -n '2,25p' "$0" | sed 's/^# \{0,1\}//'
  exit 2
}

cmd="${1:-plan}"
[ $# = 0 ] || shift
yes=0
while [ $# -gt 0 ]; do
  case "$1" in
    --yes) yes=1; shift ;;
    -h | --help) usage ;;
    *) die "unknown argument: $1 (see --help)" ;;
  esac
done
case "$cmd" in plan | compare | drill | wipe-vm | run) ;; -h | --help) usage ;; *) die "unknown command: $cmd (see --help)" ;; esac

host="${LOFT_CUTOVER_HOST:?Set LOFT_CUTOVER_HOST}"
home_project="${LOFT_CUTOVER_HOME_PROJECT:-loft}"
vm_project="${LOFT_CUTOVER_VM_PROJECT:-loft}"
vm_dir="${LOFT_CUTOVER_VM_DIR:-/opt/loft}"
dump_dir="${LOFT_CUTOVER_DUMP_DIR:-$HOME/loft-cutover}"
if [ "$host" = local ]; then
  [ "$home_project" != "$vm_project" ] || die "LOFT_CUTOVER_HOST=local needs different home and VM projects"
  echo "cutover-db: TEST MODE: the \"VM\" is this host (project $vm_project, dir $vm_dir)" >&2
fi

ssh_opts=(-o BatchMode=yes -o ConnectTimeout=15 -o ServerAliveInterval=15)
# vm '<shell command>' runs on the VM (stdin passes through). Commands are built here on purpose.
# shellcheck disable=SC2029
vm() {
  if [ "$host" = local ]; then bash -c "$1"; else ssh "${ssh_opts[@]}" "$host" "$1"; fi
}

container_q() { # <project> <service>: the running container id (docker ps -q), or empty
  echo "docker ps -q --filter label=com.docker.compose.project=$1 --filter label=com.docker.compose.service=$2"
}
home_container() { eval "$(container_q "$home_project" "$1")"; }
vm_container() { vm "$(container_q "$vm_project" "$1")"; }
vm_compose="env -u COMPOSE_PROFILES docker compose -p $vm_project -f $vm_dir/compose.prod.yml --env-file $vm_dir/.env.prod"
vm_volume="${vm_project}_postgres-data"
marker="$vm_dir/state/tunnel-armed"

# The DB fingerprint as sorted "key value" lines: the exact row count of every base table ("schema.table N"), the
# last_value of every sequence ("seq:schema.name N", `unused` before the first nextval) and the Flyway history
# as one version:checksum string ("flyway:checksums …", only when the table exists). Reads stdin SQL inside the
# container with the container's own user/db over the local socket (no password).
count_sql=$(
  cat <<'SQL'
select format('select %L, count(*) from %I.%I', table_schema || '.' || table_name, table_schema, table_name)
from information_schema.tables
where table_type = 'BASE TABLE' and table_schema not in ('pg_catalog', 'information_schema')
order by 1
\gexec
select 'seq:' || schemaname || '.' || sequencename, coalesce(last_value::text, 'unused')
from pg_sequences where schemaname not in ('pg_catalog', 'information_schema') order by 1;
select $q$select 'flyway:checksums', coalesce(string_agg(coalesce(version, 'R') || ':' || coalesce(checksum::text, '-'), ',' order by installed_rank), 'empty') from loft.flyway_schema_history$q$
where to_regclass('loft.flyway_schema_history') is not null
\gexec
SQL
)
# shellcheck disable=SC2016 # expanded inside the container
psql_in='exec psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -X -q -t -A -F " " -v ON_ERROR_STOP=1'
home_counts() { docker exec -i "$1" sh -c "$psql_in" <<<"$count_sql" | sort; }
vm_counts() { vm "docker exec -i $1 sh -c '$psql_in'" <<<"$count_sql" | sort; }
# Hash of the role/password/db the container was started with. Never printed.
# shellcheck disable=SC2016 # expanded inside the container
env_hash='printf "%s\n%s\n%s\n" "$POSTGRES_USER" "$POSTGRES_PASSWORD" "$POSTGRES_DB" | sha256sum | cut -d" " -f1'
home_env_hash() { docker exec "$1" sh -c "$env_hash"; }
vm_env_hash() { vm "docker exec $1 sh -c '$env_hash'"; }

vm_test() { # <command>: 0 = true, 1 = false; anything else (ssh 255, docker errors) stops the script
  local rc=0
  vm "$1" || rc=$?
  case "$rc" in 0 | 1) return "$rc" ;; *) die "on $host: '$1' failed (exit $rc)" ;; esac
}
armed() { vm_test "test -e $marker"; } # 0 = armed, 1 = not armed
# `docker volume inspect` exits 1 for a missing volume; ssh trouble (255) must not read as "absent".
vm_volume_exists() { vm_test "docker volume inspect $vm_volume >/dev/null 2>&1"; }

compare_counts() { # <home counts> <other counts> [<other label>]
  local required
  for required in loft.spring_session loft.spring_session_attributes loft.flyway_schema_history; do
    grep -q "^$required " <<<"$1" || die "home DB has no $required table; is this the Loft DB?"
  done
  echo "cutover-db: row counts, sequences, Flyway (home | ${3:-VM}):"
  join -a1 -a2 -e MISSING -o 0,1.2,2.2 <(grep . <<<"$1" || true) <(grep . <<<"$2" || true) | awk '{ printf "  %-40s %8s | %s\n", $1, $2, $3 }'
  if [ "$1" = "$2" ]; then
    note "compare: all $(wc -l <<<"$1") entries match: row counts, sequences, Flyway checksums (sessions included: users stay logged in)"
  else
    echo "cutover-db: compare: MISMATCH between home and ${3:-VM}" >&2
    return 1
  fi
}

wait_vm_postgres() {
  local id status=starting
  id="$(vm "$vm_compose ps -q postgres")"
  [ -n "$id" ] || die "postgres container not found on $host"
  for _ in $(seq 1 60); do
    status="$(vm "docker inspect -f '{{.State.Health.Status}}' $id")"
    [ "$status" = healthy ] && return 0
    sleep 2
  done
  die "VM postgres not healthy after 2 minutes ($status)"
}

wipe_vm() {
  ! armed || die "$host has $marker: the VM DB is the live one. Refusing to wipe it."
  note "removing postgres/server/web (and any cloudflared) of project $vm_project on $host"
  vm "$vm_compose --profile tunnel rm -sf cloudflared server web postgres" >/dev/null
  if vm_volume_exists; then
    vm "docker volume rm $vm_volume" >/dev/null
    note "removed volume $vm_volume on $host"
  else
    note "volume $vm_volume does not exist on $host (nothing to remove)"
  fi
}

home_pg="$(home_container postgres)"
[ -n "$home_pg" ] || die "no running postgres in home compose project $home_project"

case "$cmd" in
  plan)
    note "home: project $home_project, postgres $home_pg," \
      "server $( [ -n "$(home_container server)" ] && echo RUNNING || echo stopped)," \
      "web $( [ -n "$(home_container web)" ] && echo RUNNING || echo stopped)," \
      "cloudflared $( [ -n "$(home_container cloudflared)" ] && echo running || echo stopped)"
    note "home DB size: $(docker exec "$home_pg" sh -c 'exec psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -X -t -A -c "select pg_size_pretty(pg_database_size(current_database()))"')"
    df_dir="$dump_dir"
    [ -d "$df_dir" ] || df_dir="$(dirname "$dump_dir")" # plan writes nothing, not even the dump dir
    note "dump dir $dump_dir ($( [ -d "$dump_dir" ] && echo exists || echo 'not yet created')): $(df -h --output=avail "$df_dir" | tail -n 1 | tr -d ' ') free"
    if armed; then note "VM: $marker EXISTS (armed: wipe-vm/run will refuse)"; else note "VM: tunnel not armed"; fi
    vm_free="$(vm "df -h --output=avail $vm_dir | tail -n 1 | tr -d ' '")"
    vol_state="$(vm_volume_exists && echo exists || echo absent)" # an ssh failure stops here (assignment)
    note "VM: $vm_dir $vm_free free; volume $vm_volume $vol_state"
    vm_pg="$(vm_container postgres)"
    if [ -n "$vm_pg" ]; then
      if [ "$(home_env_hash "$home_pg")" = "$(vm_env_hash "$vm_pg")" ]; then
        note "VM postgres runs with the same user/password/db as home (hash)"
      else
        note "VM postgres runs with a DIFFERENT user/password/db than home: deploy from the main checkout first"
      fi
      compare_counts "$(home_counts "$home_pg")" "$(vm_counts "$vm_pg")" || true
    else
      note "VM: postgres not running"
      echo "cutover-db: home row counts:"
      home_counts "$home_pg" | sed 's/^/  /'
    fi
    if [ -n "$(home_container server)$(home_container web)" ]; then
      note "run would refuse now: home server/web are running (runbook step 1 stops them)"
    fi
    ;;
  drill)
    umask 077
    install -d -m 0700 "$dump_dir"
    dump="$(mktemp "$dump_dir/.drill-XXXXXX.dump")"
    name="loft-cutover-drill-$(date -u +%Y%m%dT%H%M%SZ)"
    trap 'rm -f "$dump"; docker rm -f "$name" >/dev/null 2>&1 || true' EXIT
    start=$SECONDS
    docker exec "$home_pg" sh -c 'exec pg_dump -Fc -U "$POSTGRES_USER" -d "$POSTGRES_DB"' >"$dump" || die "pg_dump failed"
    note "dump: $(stat -c %s "$dump") bytes in $((SECONDS - start))s"
    docker run -d --name "$name" --network none -e POSTGRES_USER=loft -e POSTGRES_DB=loft \
      -e POSTGRES_HOST_AUTH_METHOD=trust postgres:17 >/dev/null
    for _ in $(seq 1 60); do
      docker exec "$name" pg_isready -q -h 127.0.0.1 -U loft -d loft && break
      sleep 1
    done
    start=$SECONDS
    docker exec -i "$name" pg_restore -U loft -d loft --no-owner --no-acl --single-transaction --exit-on-error <"$dump" \
      || die "pg_restore into the throwaway container failed"
    note "restore into throwaway $name: $((SECONDS - start))s"
    # The home counts are taken after the dump; with the server running they may have moved on (a mismatch here
    # while the server serves users is not a failure of the dump; rerun or compare once the server is stopped).
    drill_counts="$(docker exec -i "$name" sh -c "$psql_in" <<<"$count_sql" | sort)"
    compare_counts "$(home_counts "$home_pg")" "$drill_counts" drill
    ;;
  compare)
    vm_pg="$(vm_container postgres)"
    [ -n "$vm_pg" ] || die "no running postgres in project $vm_project on $host"
    compare_counts "$(home_counts "$home_pg")" "$(vm_counts "$vm_pg")"
    ;;
  wipe-vm)
    [ "$yes" = 1 ] || die "wipe-vm deletes the VM database; add --yes"
    wipe_vm
    ;;
  run)
    [ "$yes" = 1 ] || die "run replaces the VM database; add --yes (try 'plan' first)"
    [ -z "$(home_container server)" ] || die "home server is running; stop it first (runbook step 1)"
    [ -z "$(home_container web)" ] || die "home web is running; stop it first (runbook step 1)"
    ! armed || die "$host has $marker: refusing to replace the live VM DB"
    vm "test -r $vm_dir/compose.prod.yml && test -r $vm_dir/.env.prod" \
      || die "$vm_dir/compose.prod.yml or .env.prod missing on $host: deploy first (runbook step 0)"
    # Fail before anything is removed: the postgres that step 0's deploy started runs with $vm_dir/.env.prod.
    vm_pg="$(vm_container postgres)"
    if [ -z "$vm_pg" ]; then
      # E.g. an earlier `run` died after the wipe. Starting postgres only uses $vm_dir/.env.prod (no deploy needed).
      note "no running postgres in project $vm_project on $host; starting it (postgres only)"
      vm "$vm_compose up -d --no-build postgres" >/dev/null
      wait_vm_postgres
      vm_pg="$(vm_container postgres)"
    fi
    [ "$(home_env_hash "$home_pg")" = "$(vm_env_hash "$vm_pg")" ] \
      || die "VM postgres has a different user/password/db than home: $vm_dir/.env.prod is written from the main checkout's infra/.env.prod by deploy.sh (runbook step 0)"

    ts="$(date -u +%Y%m%dT%H%M%SZ)"
    umask 077
    install -d -m 0700 "$dump_dir"
    dump="$dump_dir/loft-home-$ts.dump"
    note "dumping the home DB -> $dump"
    docker exec "$home_pg" sh -c 'exec pg_dump -Fc -U "$POSTGRES_USER" -d "$POSTGRES_DB"' >"$dump.partial" \
      || { rm -f "$dump.partial"; die "pg_dump failed"; }
    entries="$(docker exec -i "$home_pg" pg_restore --list <"$dump.partial" | grep -cv '^;')" \
      || die "the dump does not read back (pg_restore --list)"
    [ "$entries" -gt 0 ] || die "the dump has no entries"
    mv -f "$dump.partial" "$dump"
    home="$(home_counts "$home_pg")"
    echo "$home" >"$dump_dir/loft-home-$ts.counts"
    note "dump: $(stat -c %s "$dump") bytes, $entries TOC entries; counts saved to $dump_dir/loft-home-$ts.counts"

    remote_dump="$vm_dir/backups/cutover-$ts.dump.zst"
    note "shipping -> $host:$remote_dump"
    vm "install -d -m 0700 $vm_dir/backups"
    zstd -q -c "$dump" | vm "umask 077; cat >$remote_dump.partial && mv -f $remote_dump.partial $remote_dump"
    [ "$(sha256sum <"$dump" | cut -d' ' -f1)" = "$(vm "zstd -q -dc $remote_dump | sha256sum | cut -d' ' -f1")" ] \
      || die "the dump on $host differs from $dump"
    note "dump arrived intact (sha256 matches)"

    wipe_vm
    note "starting a fresh postgres on $host"
    vm "$vm_compose up -d --no-build postgres" >/dev/null
    wait_vm_postgres
    vm_pg="$(vm_container postgres)"
    [ "$(home_env_hash "$home_pg")" = "$(vm_env_hash "$vm_pg")" ] \
      || die "VM postgres has a different user/password/db than home ($vm_dir/.env.prod comes from the main checkout's infra/.env.prod: redeploy)"
    note "VM postgres has the same user/password/db as home (hash)"

    note "restoring into $host postgres $vm_pg"
    vm "zstd -q -dc $remote_dump | docker exec -i $vm_pg sh -c 'exec pg_restore -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" --no-owner --no-acl --single-transaction --exit-on-error'" \
      || die "pg_restore failed on $host (the VM DB is half-empty; fix and rerun: run --yes wipes it again)"
    compare_counts "$home" "$(vm_counts "$vm_pg")"
    note "done. The VM DB now equals the home DB. Next: runbook step 3 (start the stack, arm the tunnel)."
    note "kept: $dump (home) and $host:$remote_dump"
    ;;
esac
