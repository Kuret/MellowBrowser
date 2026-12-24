import unittest

from release_version import Version, should_publish


class ReleaseTest(unittest.TestCase):
    master = "refs/heads/master"
    first = Version("0.1.0", 1)
    next = Version("0.1.1", 2)

    def test_first_push_and_bump_publish(self):
        self.assertTrue(should_publish(self.first, None, None, "push", self.master, False))
        self.assertTrue(should_publish(self.next, self.first, self.first, "push", self.master, False))

    def test_ordinary_push_or_manual_build_skips_signing(self):
        self.assertFalse(should_publish(self.next, self.first, self.next, "push", self.master, False))
        self.assertFalse(should_publish(self.next, self.first, None, "workflow_dispatch", self.master, False))

    def test_no_pr_branch_or_tag_can_publish(self):
        self.assertFalse(should_publish(self.next, self.first, None, "pull_request", self.master, True))
        for ref in ("refs/heads/test", "refs/tags/master"):
            self.assertFalse(should_publish(self.next, self.first, None, "workflow_dispatch", ref, True))

    def test_retry_only_unpublished_versions(self):
        self.assertTrue(should_publish(self.next, self.first, None, "workflow_dispatch", self.master, True))
        with self.assertRaises(ValueError):
            should_publish(self.next, self.next, None, "workflow_dispatch", self.master, True)

    def test_both_fields_must_advance(self):
        for version in (Version("0.1.1", 1), Version("0.1.0", 2), Version("0.0.9", 5)):
            with self.assertRaises(ValueError):
                should_publish(version, self.first, self.first, "push", self.master, False)

    def test_strict_version_file(self):
        self.assertEqual(self.first, Version.parse("versionName=0.1.0\nversionCode=1\n"))
        for raw in ("versionName=0.1.0\nversionCode=1\nother=value", "versionName=v1\nversionCode=1\n",
                    "versionName=0.1.0\nversionCode=2147483648\n", "versionName=0.1.0\nversionCode=-1\n"):
            with self.assertRaises(ValueError):
                Version.parse(raw)
