#!/usr/bin/env python3
"""Read-only preflight, run on the deployment host before any container changes."""
import ipaddress
import json
import subprocess
import sys

TARGET = ipaddress.ip_network("172.30.80.0/24")


def conflicts(networks, routes, addresses):
    allowed_devices = set()
    for network in networks:
        subnets = [ipaddress.ip_network(c["Subnet"], strict=False) for c in ((network.get("IPAM") or {}).get("Config") or []) if c.get("Subnet")]
        if not any(s.version == TARGET.version and s.overlaps(TARGET) for s in subnets):
            continue
        labels = network.get("Labels") or {}
        if labels.get("com.docker.compose.project") != "loft" or labels.get("com.docker.compose.network") != "auth_backend" or subnets != [TARGET]:
            return True
        allowed_devices.add((network.get("Options") or {}).get("com.docker.network.bridge.name", "br-" + network["Id"][:12]))
    for route in routes:
        dest = route.get("dst", "default")
        if dest == "default":
            continue
        subnet = ipaddress.ip_network(dest, strict=False)
        if subnet.prefixlen and subnet.version == TARGET.version and subnet.overlaps(TARGET) and route.get("dev") not in allowed_devices:
            return True
    for interface in addresses:
        for addr in interface.get("addr_info", []):
            subnet = ipaddress.ip_network(str(addr["local"]) + "/" + str(addr["prefixlen"]), strict=False)
            if subnet.version == TARGET.version and subnet.overlaps(TARGET) and interface.get("ifname") not in allowed_devices:
                return True
    return False


def read(*args):
    return json.loads(subprocess.check_output(args))


def main():
    try:
        ids = subprocess.check_output(["docker", "network", "ls", "-q"], text=True).split()
        networks = read("docker", "network", "inspect", *ids) if ids else []
        if conflicts(networks, read("ip", "-j", "route", "show", "table", "all"), read("ip", "-j", "address", "show")):
            print("deploy: auth backend subnet overlaps another Docker or host/VCN network; stopping before container changes", file=sys.stderr)
            return 1
        return 0
    except (OSError, ValueError, KeyError, TypeError, subprocess.CalledProcessError):
        print("deploy: cannot verify auth backend subnet availability; stopping before container changes", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
