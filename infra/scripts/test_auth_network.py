import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("preflight", Path(__file__).with_name("check-auth-network.py"))
preflight = importlib.util.module_from_spec(spec)
spec.loader.exec_module(preflight)


class AuthNetworkTest(unittest.TestCase):
    def test_free_and_default_routes(self):
        self.assertFalse(preflight.conflicts([], [{"dst": "default", "dev": "eth0"}], []))

    def test_docker_overlap(self):
        other = {"IPAM": {"Config": [{"Subnet": "172.30.0.0/16"}]}}
        self.assertTrue(preflight.conflicts([other], [], []))

    def test_vcn_route_and_interface_overlap(self):
        self.assertTrue(preflight.conflicts([], [{"dst": "172.30.0.0/16", "dev": "eth0"}], []))
        self.assertTrue(preflight.conflicts([], [], [{"ifname": "eth0", "addr_info": [{"local": "172.30.80.5", "prefixlen": 24}]}]))

    def test_exact_existing_loft_bridge_is_idempotent(self):
        owned = {"Id": "a" * 64, "IPAM": {"Config": [{"Subnet": "172.30.80.0/24"}]}, "Labels": {"com.docker.compose.project": "loft", "com.docker.compose.network": "auth_backend"}}
        routes = [{"dst": "172.30.80.0/24", "dev": "br-" + "a" * 12}]
        self.assertFalse(preflight.conflicts([owned], routes, []))
        self.assertTrue(preflight.conflicts([owned], routes + [{"dst": "172.30.0.0/16", "dev": "eth0"}], []))


if __name__ == "__main__":
    unittest.main()
