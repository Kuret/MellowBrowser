import unittest

from upstream import stable


class UpstreamTest(unittest.TestCase):
    def test_numeric_order_skips_development_builds(self):
        versions = [
            "99.0.20260101000000", "164.0a1.20260202000000", "163.0b1.20260202000000",
            "162.0.20260114123456", "162.0.20260114123455",
        ]
        rows = "".join(f"<version>{v}</version>" for v in versions)
        xml = f"<metadata><versioning><versions>{rows}</versions></versioning></metadata>"
        self.assertEqual(stable(xml), "162.0.20260114123456")

    def test_no_stable_build_does_not_pass(self):
        with self.assertRaises(ValueError):
            stable("<metadata/>")
