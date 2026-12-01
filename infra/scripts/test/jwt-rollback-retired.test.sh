#!/usr/bin/env bash
# The retired entry point must stop before external commands or creating evidence.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir "$work/bin"
export RETIRED_PROOF_CALLS="$work/calls" PROOF_EVIDENCE="$work/evidence"
for command in docker mktemp openssl node ssh; do
  printf '%s\n' '#!/usr/bin/env bash' 'echo invoked >>"$RETIRED_PROOF_CALLS"; exit 99' >"$work/bin/$command"
done
chmod +x "$work/bin/"*
for argument in '' --disposable-drill; do
  status=0
  PATH="$work/bin:$PATH" bash "$here/../jwt-rollback-proof.sh" "$argument" >"$work/output" 2>&1 || status=$?
  [ "$status" = 1 ]
  grep -Fxq 'obsolete after V45: images older than 051bce05 cannot boot on this schema; see ADR-0053' "$work/output"
  [ ! -e "$RETIRED_PROOF_CALLS" ] && [ ! -e "$PROOF_EVIDENCE" ]
done
echo 'ok   retired proof rejects ordinary and drill invocations before setup'
