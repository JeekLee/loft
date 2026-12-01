#!/usr/bin/env bash
# Ensure everything infra/oci manages, in order. Safe to rerun: each step says
# "already exists" when there is nothing to do. Pass --yes to allow the one-time public IP
# swap (see public-ip.sh); without it, apply stops there if the swap is still pending.
# imds.sh (IMDSv2 only on the VM shared with the predecessor project) changes nothing unless the operator asks
# for it explicitly with --with-imds --yes; otherwise it only reports.
#
# usage: infra/oci/apply.sh [--dry-run] [--yes] [--with-imds]
set -euo pipefail
dir=$(dirname "$0")
args=() rest=() with_imds=0 yes=0
for a in "$@"; do
  case "$a" in
    --with-imds) with_imds=1 ;;
    --yes) yes=1; args+=("$a") ;;
    *) args+=("$a"); rest+=("$a") ;;
  esac
done
echo "== public-ip"
bash "$dir/public-ip.sh" ${args[@]+"${args[@]}"}
for s in nsg host-firewall buckets identity; do
  echo "== $s"
  bash "$dir/$s.sh" ${rest[@]+"${rest[@]}"}
done
echo "== imds"
if [ "$with_imds" = 1 ] && [ "$yes" = 1 ]; then
  bash "$dir/imds.sh" ${rest[@]+"${rest[@]}"} --yes
else
  bash "$dir/imds.sh" ${rest[@]+"${rest[@]}"}
fi
