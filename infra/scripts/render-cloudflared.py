#!/usr/bin/env python3
"""Render tunnel and optional LiveKit configuration from literal deployment settings."""
import os
import ipaddress
import re
import sys
import uuid
from pathlib import Path

settings = dict(line.split("=", 1) for line in Path(sys.argv[1]).read_text().splitlines()
                if re.match(r"^[A-Z][A-Z0-9_]*=", line))
value = os.environ.get("LOFT_CLOUDFLARED_TUNNEL_ID", settings.get("LOFT_CLOUDFLARED_TUNNEL_ID", ""))
try:
    value = str(uuid.UUID(value))
except ValueError:
    sys.exit("Set LOFT_CLOUDFLARED_TUNNEL_ID to a valid UUID")
template = Path(__file__).resolve().parents[1] / "cloudflared/loft.yml"
Path(sys.argv[2]).write_text(template.read_text().replace("${LOFT_CLOUDFLARED_TUNNEL_ID}", value))
if len(sys.argv) > 3:
    try:
        peer = ipaddress.IPv4Network(os.environ.get("LOFT_OCI_IP", settings.get("LOFT_OCI_IP", "")) + "/32")
    except ValueError:
        sys.exit("Set LOFT_OCI_IP to a valid IPv4 address")
    interface = os.environ.get("LOFT_LIVEKIT_INTERFACE", settings.get("LOFT_LIVEKIT_INTERFACE", ""))
    if not re.fullmatch(r"[a-zA-Z0-9_.:-]+", interface):
        sys.exit("Set LOFT_LIVEKIT_INTERFACE to the deployment network interface")
    livekit = (template.parents[1] / "livekit/livekit.yaml").read_text()
    denies = "\n".join('    - "' + str(net) + '"' for net in sorted(ipaddress.IPv4Network("0.0.0.0/0").address_exclude(peer)))
    livekit = re.sub(r"  deny_peer_cidrs:\n(?:    - .*\n)+", "  deny_peer_cidrs:\n" + denies + "\n", livekit)
    livekit = livekit.replace("      - eth0", "      - " + interface)
    Path(sys.argv[3]).write_text(livekit)
