#!/usr/bin/env bash
# Ensure everything infra/oci manages, in order. Safe to rerun: each step says
# "already exists" when there is nothing to do. Pass --yes to allow the one-time public IP
# swap (see public-ip.sh); without it, apply stops there if the swap is still pending.
#
# usage: infra/oci/apply.sh [--dry-run] [--yes]
set -euo pipefail
dir=$(dirname "$0")
rest=()
for a in "$@"; do [ "$a" = --yes ] || rest+=("$a"); done
echo "== public-ip"
bash "$dir/public-ip.sh" "$@"
for s in nsg host-firewall buckets identity imds; do
  echo "== $s"
  bash "$dir/$s.sh" ${rest[@]+"${rest[@]}"}
done
