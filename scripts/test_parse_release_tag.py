# /// script
# requires-python = ">=3.10"
# dependencies = []
# ///
"""Unit tests for scripts/parse_release_tag.py."""

from __future__ import annotations

import contextlib
import io
import unittest

from parse_release_tag import ReleaseVersion, main, parse_release_tag


class ParseReleaseTagTest(unittest.TestCase):
    def test_valid_stable_and_prerelease_tags(self) -> None:
        cases = [
            ("v0.1.0", ReleaseVersion("0.1.0", 100999, False)),
            ("v0.1.0-alpha.1", ReleaseVersion("0.1.0-alpha.1", 100101, True)),
            ("v0.1.0-alpha.199", ReleaseVersion("0.1.0-alpha.199", 100299, True)),
            ("v0.1.0-beta.1", ReleaseVersion("0.1.0-beta.1", 100301, True)),
            ("v0.1.0-beta.199", ReleaseVersion("0.1.0-beta.199", 100499, True)),
            ("v0.1.0-rc.1", ReleaseVersion("0.1.0-rc.1", 100501, True)),
            ("v0.1.0-rc.2", ReleaseVersion("0.1.0-rc.2", 100502, True)),
            ("v0.1.0-rc.498", ReleaseVersion("0.1.0-rc.498", 100998, True)),
            ("v0.1.1", ReleaseVersion("0.1.1", 101999, False)),
            ("v0.2.0", ReleaseVersion("0.2.0", 200999, False)),
            ("v1.0.0", ReleaseVersion("1.0.0", 10000999, False)),
            ("v209.99.99", ReleaseVersion("209.99.99", 2099999999, False)),
            ("v0.0.0-alpha.1", ReleaseVersion("0.0.0-alpha.1", 101, True)),
        ]
        for tag, expected in cases:
            with self.subTest(tag=tag):
                actual = parse_release_tag(tag)
                self.assertEqual(actual, expected)
                self.assertGreater(actual.version_code, 0)
                self.assertLess(actual.version_code, 2_100_000_000)

    def test_version_codes_are_strictly_monotonic(self) -> None:
        ordered_tags = [
            "v0.1.0-alpha.1",
            "v0.1.0-alpha.199",
            "v0.1.0-beta.1",
            "v0.1.0-beta.199",
            "v0.1.0-rc.1",
            "v0.1.0-rc.498",
            "v0.1.0",
            "v0.1.1-alpha.1",
            "v0.1.1",
            "v0.2.0-alpha.1",
            "v0.2.0",
            "v1.0.0",
        ]
        codes = [parse_release_tag(tag).version_code for tag in ordered_tags]
        for prev_tag, prev_code, next_tag, next_code in zip(
            ordered_tags,
            codes,
            ordered_tags[1:],
            codes[1:],
        ):
            self.assertLess(
                prev_code,
                next_code,
                f"{prev_tag} ({prev_code}) must be < {next_tag} ({next_code})",
            )

    def test_rejects_invalid_tags(self) -> None:
        invalid_tags = [
            "",
            "0.1.0",
            "v0.1",
            "v0.1.0.0",
            "v01.0.0",
            "v0.01.0",
            "v0.1.00",
            "v210.0.0",
            "v0.100.0",
            "v0.0.100",
            "v0.1.0-rc.0",
            "v0.1.0-rc.01",
            "v0.1.0-alpha.200",
            "v0.1.0-beta.200",
            "v0.1.0-rc.499",
            "v0.1.0-dev.1",
            "v0.1.0-rc",
            "v0.1.0+build1",
            " v0.1.0",
            "v0.1.0\n",
            "refs/tags/v0.1.0",
        ]
        for tag in invalid_tags:
            with self.subTest(tag=tag):
                with self.assertRaises(ValueError):
                    parse_release_tag(tag)

    def test_cli_prints_github_output_lines_for_valid_tag(self) -> None:
        stdout = io.StringIO()
        stderr = io.StringIO()
        with contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
            rc = main(["v0.1.0-rc.1"])
        self.assertEqual(rc, 0)
        self.assertEqual(
            stdout.getvalue(),
            "version_name=0.1.0-rc.1\nversion_code=100501\nis_prerelease=true\n",
        )
        self.assertEqual(stderr.getvalue(), "")

    def test_cli_prints_error_and_returns_nonzero_for_invalid_tag(self) -> None:
        stdout = io.StringIO()
        stderr = io.StringIO()
        with contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
            rc = main(["v0.1.0-dev.1"])
        self.assertNotEqual(rc, 0)
        self.assertEqual(stdout.getvalue(), "")
        self.assertTrue(stderr.getvalue().strip())


if __name__ == "__main__":
    unittest.main()
