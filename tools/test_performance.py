import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from performance import compare, PHONE, REFERENCE, SMOKE, summary, timings


class PerformanceTest(unittest.TestCase):
    def setUp(self):
        folder = TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.reference = json.loads(REFERENCE.read_text())
        self.phone = self.root / PHONE
        self.smoke = self.root / SMOKE
        self.phone.parent.mkdir(parents=True)
        self.smoke.parent.mkdir(parents=True)
        self.phone.write_text(
            "".join(f"I MellowMetrics: firstPagePaintMs={v}\n" for v in [25, 16, 20, 8800, 40]) +
            "I MellowMetrics: tabSwitchMs=51\n" * 8
        )
        self.smoke.write_text("I MellowMetrics: launchMs=1210\n")

    def test_device_samples_exclude_unrelated_logs(self):
        (self.smoke.parent / "logcat-other.txt").write_text("I MellowMetrics: launchMs=1\n")
        report = compare(timings(self.root), self.reference)
        self.assertEqual(report["firstPagePaintMs"]["median"], 25)
        self.assertEqual(report["launchMs"]["median"], 1210)
        self.assertEqual(report["tabSwitchMs"]["median"], 51)
        self.assertTrue(all(row["passed"] for row in report.values()))
        self.assertIn("Warm tab switch", summary(report))

    def test_missing_duplicate_and_incomplete_logs_fail(self):
        for content in ["", "MellowMetrics: launchMs=-1\n", "MellowMetrics: launchMs=1\n" * 2]:
            self.smoke.write_text(content)
            with self.assertRaises(ValueError):
                timings(self.root)
        self.smoke.write_text("MellowMetrics: launchMs=1000\n")
        self.phone.write_text("MellowMetrics: firstPagePaintMs=123\n")
        with self.assertRaises(ValueError):
            timings(self.root)
        self.phone.unlink()
        with self.assertRaises(FileNotFoundError):
            timings(self.root)

    def test_all_limits_are_enforced(self):
        for key in ["launchMs", "firstPagePaintMs", "tabSwitchMs", "apkBytes"]:
            with self.subTest(key=key):
                limit = self.reference[key]["limit"]
                self.assertTrue(compare({key: [limit]}, self.reference)[key]["passed"])
                over = compare({key: [limit + 1]}, self.reference)
                self.assertFalse(over[key]["passed"])
                self.assertIn("Over limit", summary(over))
                with self.assertRaises(ValueError):
                    compare({key: [0]}, self.reference)
