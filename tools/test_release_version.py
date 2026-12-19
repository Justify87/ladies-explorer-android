import unittest

from release_version import auto_bump, commit_bump, next_version, version_code


class ReleaseVersionTest(unittest.TestCase):
    def test_commit_bump(self):
        self.assertEqual(commit_bump("fix: x", ""), "patch")
        self.assertEqual(commit_bump("wo-m3: Seite bauen", ""), "patch")
        self.assertEqual(commit_bump("feat(ui): x", ""), "minor")
        self.assertEqual(commit_bump("wo-12: feat: x", ""), "minor")
        self.assertEqual(commit_bump("refactor!: x", ""), "major")
        self.assertEqual(commit_bump("fix: x", "BREAKING CHANGE: y"), "major")

    def test_highest_bump_wins(self):
        self.assertEqual(auto_bump([("fix: a", ""), ("feat: b", "")]), "minor")
        self.assertIsNone(auto_bump([]))

    def test_next_version_and_code(self):
        self.assertEqual(next_version((1, 2, 3), "major"), (2, 0, 0))
        self.assertEqual(next_version((1, 2, 3), "minor"), (1, 3, 0))
        self.assertEqual(next_version((1, 2, 3), "patch"), (1, 2, 4))
        self.assertEqual(version_code((1, 2, 3)), 10203)
        with self.assertRaises(ValueError):
            version_code((1, 100, 0))


if __name__ == "__main__":
    unittest.main()
