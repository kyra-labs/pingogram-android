"""Tests of update_file.py: python3 -m unittest discover -s tools/ci -p 'test_*.py' (ci.yml runs them)."""

import datetime
import hashlib
import io
import json
import re
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path

import update_file as uf

REPOSITORY = Path(__file__).resolve().parents[2]
VERSION = "2.10.0"
TODAY = datetime.date(2027, 1, 7)
CHANGELOG = """# Changelog

## [Unreleased]

### Added

- Not released yet.

## [2.10.0] - 2027-01-05

A sentence before the first heading.

### Added

- **Bold**, `code`, *italic* and [a link](https://example.org/a?b=1&c=2) keep
  their text, and <angle> & 2 * 3 stay.
  - A nested one.

### Removed

- An old button.

### Changed

- A page.

### Security

- A lock.

### Fixed

- A crash.

### Internal

- Not for users.

## [2.9.0] - 2026-12-25

### Fixed

- Older.
"""


def badging(version=VERSION, code=2100000, min_sdk="minSdkVersion:'26'"):
    return (
        f"package: name='dev.kyralabs.pingogram' versionCode='{code}' versionName='{version}' "
        f"platformBuildVersionName='17' compileSdkVersion='37'\n{min_sdk}\ntargetSdkVersion:'36'\n"
    )


class UpdateFileTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.dist = Path(directory.name)
        self.add_apks(VERSION)

    def add_apks(self, version):
        for suffix in ("", "-gms"):
            for abi in ("arm64-v8a", "armeabi-v7a", "x86_64", "universal"):
                name = f"pingogram-{version}-{abi}{suffix}.apk"
                (self.dist / name).write_bytes(name.encode() * 3)

    def build(self, changelog=CHANGELOG, version=VERSION, output=None):
        data = uf.update_file(version, self.dist, changelog, lambda apk: output or badging(), today=TODAY)
        return json.loads(data)

    def test_names_the_version_from_the_universal_apk(self):
        asked = []
        uf.update_file(VERSION, self.dist, CHANGELOG, lambda apk: asked.append(apk.name) or badging())
        document = self.build(output=badging(min_sdk="sdkVersion:'28'"))

        self.assertEqual(asked, ["pingogram-2.10.0-universal.apk"])
        self.assertEqual(
            list(document), ["format", "versionName", "versionCode", "minSdk", "date", "notes", "files"]
        )
        self.assertEqual(document["format"], 1)
        self.assertEqual(document["versionName"], "2.10.0")
        self.assertEqual(document["versionCode"], 2100000)
        self.assertEqual(document["minSdk"], 28)
        self.assertEqual(document["date"], "2027-01-05")

    def test_lists_the_eight_files_with_their_size_and_checksum(self):
        files = self.build()["files"]

        self.assertEqual(
            [(file["flavor"], file["abi"], file["name"]) for file in files],
            [
                (flavor, abi, f"pingogram-2.10.0-{abi}{suffix}.apk")
                for flavor, suffix in (("foss", ""), ("gms", "-gms"))
                for abi in ("arm64-v8a", "armeabi-v7a", "x86_64", "universal")
            ],
        )
        for file in files:
            content = file["name"].encode() * 3
            self.assertEqual(file["size"], len(content))
            self.assertEqual(file["sha256"], hashlib.sha256(content).hexdigest())

    def test_other_files_beside_the_apks_do_not_matter(self):
        (self.dist / "SHA256SUMS.txt").write_text("")
        (self.dist / "pingogram-2.10.0-gmsRelease.aab").write_text("")

        self.assertEqual(len(self.build()["files"]), 8)

    def test_fails_when_a_file_is_missing_or_unexpected(self):
        (self.dist / "pingogram-2.10.0-x86_64-gms.apk").rename(self.dist / "pingogram-2.10.0-x86-gms.apk")

        with self.assertRaises(uf.UpdateFileError) as error:
            self.build()
        self.assertIn("pingogram-2.10.0-x86_64-gms.apk is missing", str(error.exception))
        self.assertIn("pingogram-2.10.0-x86-gms.apk is unexpected", str(error.exception))

    def test_fails_when_the_apk_is_not_the_versions(self):
        for output in (badging(code=2100002), badging(code=2090100), badging(version="2.9.0"), "nothing"):
            with self.subTest(output), self.assertRaises(uf.UpdateFileError):
                self.build(output=output)
        for version in ("2.10", "v2.10.0"):
            with self.subTest(version), self.assertRaises(uf.UpdateFileError):
                uf.expected_version_code(version)

    def test_a_pre_release_has_the_version_code_of_its_version(self):
        for apk in self.dist.iterdir():
            apk.unlink()
        self.add_apks("2.10.0-beta.1")

        document = self.build(version="2.10.0-beta.1", output=badging(version="2.10.0-beta.1"))

        self.assertEqual((document["versionName"], document["versionCode"]), ("2.10.0-beta.1", 2100000))

    def test_notes_are_plain_text_of_three_kinds(self):
        self.assertEqual(
            self.build()["notes"],
            [
                {
                    "kind": "added",
                    "items": [
                        "Bold, code, italic and a link keep their text, and <angle> & 2 * 3 stay.",
                        "A nested one.",
                    ],
                },
                {"kind": "changed", "items": ["An old button.", "A page."]},
                {"kind": "fixed", "items": ["A lock.", "A crash."]},
            ],
        )

    def test_a_missing_section_gives_todays_date_and_no_notes(self):
        document = self.build(changelog="# Changelog\n\n## [2.9.0] - 2026-12-25\n\n### Added\n\n- Older.\n")

        self.assertEqual((document["date"], document["notes"]), ("2027-01-07", []))

    def test_the_file_stays_under_its_limit_and_keeps_its_files(self):
        long = "".join(f"- {number} {'x' * 1000}\n" for number in range(400))
        changelog = f"## [2.10.0] - 2027-01-05\n\n### Added\n\n{long}\n### Fixed\n\n- A crash.\n"

        data = uf.update_file(VERSION, self.dist, changelog, lambda apk: badging())
        document = json.loads(data)

        self.assertLess(len(data), 256 * 1024)
        self.assertEqual(len(document["files"]), 8)
        self.assertEqual([note["kind"] for note in document["notes"]], ["added"])
        self.assertTrue(document["notes"][0]["items"][0].startswith("0 x"))

    def test_the_notes_of_2_9_1(self):
        changelog = (REPOSITORY / "CHANGELOG.md").read_text(encoding="utf-8")
        _, date, section = uf.changelog_section(changelog, "2.9.1")
        notes = uf.read_notes(section)

        self.assertEqual(date.isoformat(), "2026-12-26")
        self.assertEqual(
            [(note["kind"], len(note["items"])) for note in notes], [("added", 2), ("changed", 9), ("fixed", 13)]
        )
        self.assertEqual(
            notes[0]["items"][0],
            "While you write, a preview of the first link shows above the message field. Its close button sends the "
            "message without it.",
        )
        for item in [item for note in notes for item in note["items"]]:
            self.assertIsNone(re.search(r"\n|  |^[-*]|\*\*|`|\]\(", item), item)

    def test_takes_the_newest_build_tools(self):
        for version in ("9.0.0", "36.0.0", "35.0.1"):
            tool = self.dist / "build-tools" / version / "aapt2"
            tool.parent.mkdir(parents=True)
            tool.touch()

        self.assertEqual(uf.newest_aapt2({"ANDROID_HOME": str(self.dist)}).parent.name, "36.0.0")
        with self.assertRaises(uf.UpdateFileError):
            uf.newest_aapt2({})

    def test_writes_the_file_beside_the_apks_and_nothing_when_it_fails(self):
        aapt2 = self.dist / "aapt2"
        aapt2.write_text(f"#!/bin/sh\ncat <<'END'\n{badging()}END\n")
        aapt2.chmod(0o755)
        changelog = self.dist / "CHANGELOG.md"
        changelog.write_text(CHANGELOG, encoding="utf-8")
        arguments = ["--dist", str(self.dist), "--changelog", str(changelog), "--aapt2", str(aapt2), "--version"]

        with redirect_stdout(io.StringIO()) as output:
            self.assertEqual(uf.main([*arguments, "2.11.0"]), 1)
            self.assertFalse((self.dist / "update.json").exists())
            self.assertEqual(uf.main([*arguments, VERSION]), 0)

        self.assertIn("::error::pingogram-2.11.0-arm64-v8a.apk is missing", output.getvalue())
        self.assertEqual(json.loads((self.dist / "update.json").read_text())["versionCode"], 2100000)


if __name__ == "__main__":
    unittest.main()
