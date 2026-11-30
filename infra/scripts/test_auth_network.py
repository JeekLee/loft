import importlib.util
from pathlib import Path
import unittest
from unittest.mock import patch
import contextlib
import io

spec = importlib.util.spec_from_file_location("preflight", Path(__file__).with_name("check-auth-network.py"))
preflight = importlib.util.module_from_spec(spec)
spec.loader.exec_module(preflight)


class AuthNetworkTest(unittest.TestCase):
    def test_free_and_default_routes(self):
        self.assertFalse(preflight.conflicts([], [{"dst": "default", "dev": "eth0"}], []))

    def test_builtin_host_none_and_null_ipam_are_not_subnets(self):
        networks = [
            {"Name": "host", "Driver": "host", "IPAM": {"Driver": "default", "Options": None, "Config": None}},
            {"Name": "none", "Driver": "null", "IPAM": {"Driver": "default", "Options": None, "Config": None}},
            {"Name": "empty", "IPAM": None},
        ]
        self.assertFalse(preflight.conflicts(networks, [], []))
        networks.append({"IPAM": {"Config": [{"Subnet": "172.30.0.0/16"}]}})
        self.assertTrue(preflight.conflicts(networks, [], []))

    def test_malformed_nullable_shape_fails_closed_without_traceback(self):
        with patch.object(preflight.subprocess, "check_output", return_value="id"), patch.object(preflight, "read", side_effect=TypeError), contextlib.redirect_stderr(io.StringIO()) as errors:
            self.assertEqual(preflight.main(), 1)
        self.assertIn("cannot verify", errors.getvalue())
        self.assertNotIn("Traceback", errors.getvalue())

    def test_preflight_precedes_rollback_tag_rewrite_and_normal_env_copy(self):
        script = Path(__file__).with_name("deploy.sh").read_text()
        rollback = script.split('if [ "$mode" = rollback ]; then', 1)[1].split("# --- deploy", 1)[0]
        self.assertLess(rollback.index("check_auth_network"), rollback.index("echo LOFT_IMAGE_TAG="))
        normal = script.split("# --- deploy", 1)[1]
        self.assertLess(normal.index("check_auth_network"), normal.index("# VM-side env:"))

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
