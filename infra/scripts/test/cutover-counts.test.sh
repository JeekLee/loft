#!/usr/bin/env bash
# Exercise the real compare entry point with fake Docker/SSH and post-V45 counts.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir "$work/bin"
export CUTOVER_TEST_HOME="$work/home" CUTOVER_TEST_VM="$work/vm"
printf '%s\n' '#!/usr/bin/env bash' 'case "$*" in' \
  '  "ps -q "*) echo home-postgres ;;' \
  '  "exec -i home-postgres "*) cat >/dev/null; cat "$CUTOVER_TEST_HOME" ;;' \
  '  *) echo "unexpected Docker call: $*" >&2; exit 99 ;;' 'esac' >"$work/bin/docker"
printf '%s\n' '#!/usr/bin/env bash' 'case "$*" in' \
  '  *"docker ps -q "*) echo vm-postgres ;;' \
  '  *"docker exec -i vm-postgres "*) cat >/dev/null; cat "$CUTOVER_TEST_VM" ;;' \
  '  *) echo "unexpected SSH call: $*" >&2; exit 99 ;;' 'esac' >"$work/bin/ssh"
chmod +x "$work/bin/"*
export PATH="$work/bin:$PATH" LOFT_CUTOVER_HOST=fixture-only
printf '%s\n' 'flyway:checksums 44:111,45:222' 'loft.flyway_schema_history 45' 'loft.users 2' >"$CUTOVER_TEST_HOME"
cp "$CUTOVER_TEST_HOME" "$CUTOVER_TEST_VM"
bash "$here/../cutover-db.sh" compare >"$work/output" 2>&1
grep -q 'entries match: row counts, sequences, Flyway checksums' "$work/output"
! grep -q 'sessions included' "$work/output"
echo 'ok   post-V45 databases compare without session tables'

printf '%s\n' 'flyway:checksums 44:111,45:222' 'loft.flyway_schema_history 45' 'loft.users 3' >"$CUTOVER_TEST_VM"
if bash "$here/../cutover-db.sh" compare >"$work/output" 2>&1; then
  echo 'FAIL: mismatched business rows accepted' >&2; exit 1
fi
grep -q 'MISMATCH' "$work/output"
echo 'ok   business row mismatches still fail'

printf '%s\n' 'loft.users 2' >"$CUTOVER_TEST_HOME"
cp "$CUTOVER_TEST_HOME" "$CUTOVER_TEST_VM"
if bash "$here/../cutover-db.sh" compare >"$work/output" 2>&1; then
  echo 'FAIL: missing migration history accepted' >&2; exit 1
fi
grep -q 'home DB has no loft.flyway_schema_history table' "$work/output"
echo 'ok   migration history remains required'
