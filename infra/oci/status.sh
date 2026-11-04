#!/usr/bin/env bash
# Read-only: print the state of everything infra/oci manages, by running each ensure script
# with --dry-run (each says "already exists" or what it would change).
#
# usage: infra/oci/status.sh
set -euo pipefail
dir=$(dirname "$0")
for s in public-ip nsg host-firewall buckets identity imds; do
  echo "== $s"
  bash "$dir/$s.sh" --dry-run
done
