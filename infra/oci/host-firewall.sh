#!/usr/bin/env bash
# Ensure example-host's host firewall (iptables INPUT) accepts the same ports as the NSG
# (M7 R4/R5). LiveKit and Caddy run with host networking, so INPUT is the chain that matters.
#
# Two places, kept identical:
#   live:  iptables -I INPUT <pos of the final REJECT> ...
#   boot:  lines inserted into /etc/iptables/rules.v4 just before `-A INPUT -j REJECT ...`
# Never `netfilter-persistent save`: it would freeze Docker's (and the predecessor project's) dynamic rules
# into rules.v4. rules.v4 is backed up before the first edit.
#
# usage: infra/oci/host-firewall.sh [--dry-run]     (runs over `ssh $LOFT_OCI_SSH_HOST`, sudo)
set -euo pipefail
# shellcheck source=infra/oci/lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"

# The remote half. Rules are written exactly as `iptables -S` prints them, so the live
# chain and the file can be compared line by line.
# shellcheck disable=SC2016  # expanded on the VM, not here
remote='
set -euo pipefail
DRY_RUN=$1
FILE=/etc/iptables/rules.v4
REJECT_LINE="-A INPUT -j REJECT --reject-with icmp-host-prohibited"
RULES=(
  "-A INPUT -p tcp -m state --state NEW -m tcp --dport 80 -m comment --comment \"loft: Caddy HTTP (ACME HTTP-01 + redirect)\" -j ACCEPT"
  "-A INPUT -p tcp -m state --state NEW -m tcp --dport 443 -m comment --comment \"loft: Caddy TLS (lk signalling + TURN/TLS)\" -j ACCEPT"
  "-A INPUT -p tcp -m state --state NEW -m tcp --dport 7881 -m comment --comment \"loft: LiveKit ICE/TCP\" -j ACCEPT"
  "-A INPUT -p udp -m udp --dport 3478 -m comment --comment \"loft: LiveKit TURN/UDP\" -j ACCEPT"
  "-A INPUT -p udp -m udp --dport 50000:50100 -m comment --comment \"loft: LiveKit WebRTC media\" -j ACCEPT"
)
say() { printf "[host-firewall@%s] %s\n" "$(hostname)" "$*"; }

grep -qxF -- "$REJECT_LINE" "$FILE" || { say "ERROR: \"$REJECT_LINE\" not in $FILE"; exit 1; }
pending=0
# File edits go to a candidate copy first; it replaces rules.v4 only after it parses.
cand=$(mktemp); trap "rm -f \$cand" EXIT
cat "$FILE" > "$cand"
for rule in "${RULES[@]}"; do
  eval "args=($rule)"
  check=("${args[@]}"); check[0]=-C
  if iptables "${check[@]}" 2>/dev/null; then
    say "live: already present: $rule"
  else
    pending=1
    pos=$(iptables -L INPUT --line-numbers -n | awk "\$2==\"REJECT\" {print \$1; exit}")
    [ -n "$pos" ] || { say "ERROR: no REJECT in INPUT"; exit 1; }
    ins=("${args[@]}"); ins[0]=-I; ins=("${ins[@]:0:2}" "$pos" "${ins[@]:2}")
    if [ "$DRY_RUN" = 1 ]; then say "live: DRY-RUN would insert at $pos: $rule"
    else iptables "${ins[@]}"; say "live: inserted at $pos: $rule"; fi
  fi
  if grep -qxF -- "$rule" "$cand"; then
    say "file: already present: $rule"
  else
    pending=1
    next=$(mktemp)
    awk -v r="$rule" -v rej="$REJECT_LINE" "\$0==rej {print r} {print}" "$cand" > "$next"
    cat "$next" > "$cand"; rm -f "$next"
    if [ "$DRY_RUN" = 1 ]; then say "file: DRY-RUN would insert before the INPUT REJECT: $rule"
    else say "file: staged: $rule"; fi
  fi
done

if [ "$DRY_RUN" = 1 ] && [ "$pending" = 1 ]; then
  say "proof skipped: changes pending (run without --dry-run)"
  exit 0
fi

if [ "$DRY_RUN" != 1 ] && ! cmp -s "$cand" "$FILE"; then
  iptables-restore --test < "$cand" || { say "ERROR: staged rules.v4 does not parse; $FILE left unchanged"; exit 1; }
  bak="$FILE.bak-loft-$(date -u +%Y%m%dT%H%M%SZ)"
  cp -p "$FILE" "$bak"; say "file: backup $bak"
  cat "$cand" > "$FILE"   # in place: keeps owner and mode
  if ! iptables-restore --test < "$FILE"; then
    cat "$bak" > "$FILE"; say "ERROR: written $FILE does not parse; restored $bak"; exit 1
  fi
  say "file: installed"
fi

# Proof (also under --dry-run, read-only): the loft lines in the live chain and in the file
# are identical, in order, and both come before the final REJECT; the file parses.
live=$(iptables -S INPUT | grep -F "loft: " || true)
file=$(grep -F "loft: " "$FILE" || true)
[ "$live" = "$file" ] || { say "ERROR: live and file loft rules differ"; diff <(echo "$live") <(echo "$file") || true; exit 1; }
iptables -S INPUT | awk "/loft: /{l=NR} /-j REJECT/{r=NR} END{exit !(l && r && l<r)}" || { say "ERROR: live loft rules not before REJECT"; exit 1; }
awk -v rej="$REJECT_LINE" "/loft: /{l=NR} \$0==rej{r=NR} END{exit !(l && r && l<r)}" "$FILE" || { say "ERROR: file loft rules not before REJECT"; exit 1; }
iptables-restore --test < "$FILE"
say "ok: $(echo "$live" | wc -l) loft rules, live == $FILE, before the REJECT; iptables-restore --test passes"
'

log "host $LOFT_OCI_SSH_HOST"
# The script travels as an argument (not stdin) so no remote command can swallow it.
# shellcheck disable=SC2029  # expanded here on purpose
ssh -o BatchMode=yes "$LOFT_OCI_SSH_HOST" "sudo bash -c $(printf %q "$remote") host-firewall $DRY_RUN" </dev/null
