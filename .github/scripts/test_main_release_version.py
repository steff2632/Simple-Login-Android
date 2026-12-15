import unittest

from main_release_version import release_version


class ReleaseVersionTest(unittest.TestCase):
    def test_increments_highest_semantic_version_including_prereleases(self):
        tags = ["1.22.0", "2.0.0-alpha.3", "V1.99.99-abcdef1", "not-a-version"]

        self.assertEqual(
            release_version("commit", tags, lambda tag: "other", "1234567"),
            "V2.0.1-1234567",
        )

    def test_increments_existing_main_release(self):
        self.assertEqual(
            release_version(
                "new-commit", ["V2.0.1-abcdef1"], lambda tag: "old-commit", "1234567"
            ),
            "V2.0.2-1234567",
        )

    def test_reuses_tag_for_same_commit_on_rerun(self):
        tags = ["V2.0.1-abcdef1", "V2.0.2-1234567"]
        commits = {"V2.0.1-abcdef1": "original", "V2.0.2-1234567": "newer"}

        self.assertEqual(
            release_version("original", tags, commits.__getitem__, "abcdef12"),
            "V2.0.1-abcdef1",
        )

    def test_requires_existing_semantic_version(self):
        with self.assertRaisesRegex(ValueError, "No semantic-version tags"):
            release_version("commit", ["release-1"], lambda tag: "other", "1234567")


if __name__ == "__main__":
    unittest.main()
