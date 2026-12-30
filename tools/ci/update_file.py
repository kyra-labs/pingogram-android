#!/usr/bin/env python3
"""Writes the update file of a release, which Pingogram's in-app updater reads (docs/RELEASE.md, "In-app updates").

    update_file.py --version 2.10.0 --dist dist --changelog CHANGELOG.md [--aapt2 <path>]

It reads the 8 APKs in --dist and writes update.json beside them: the version, its notes and each APK's size and
SHA-256. The version code and the minimum SDK come from the universal APK, read with aapt2 from the newest build-tools
under ANDROID_HOME. The date and the notes come from the version's CHANGELOG section as plain text: "Added", "Changed"
and "Fixed" are the three kinds, what was removed counts as changed, and security fixes as fixed.

Exits 1, so nothing is published, when an APK is missing or unexpected, or when the universal APK is not the version's.
A version without a CHANGELOG section gets today's date and no notes. The standard library is all it needs.
"""

import argparse
import datetime
import html
import json
import os
import re
import subprocess
import sys
from pathlib import Path

from telegram_publish import asset_name, changelog_section, inline, sha256_of

FORMAT = 1
SIZE_LIMIT = 256 * 1024
FLAVORS = ("foss", "gms")
ABIS = ("arm64-v8a", "armeabi-v7a", "x86_64", "universal")
KINDS = {
    "added": "added",
    "changed": "changed",
    "deprecated": "changed",
    "removed": "changed",
    "fixed": "fixed",
    "security": "fixed",
}


class UpdateFileError(Exception):
    """The release is not what its update file would say."""


def plain(markdown):
    """Markdown as plain text: code, links, bold and italics keep only their text."""
    return html.unescape(re.sub(r"<[^>]*>", "", inline(markdown)))


def read_notes(section):
    """The bullets of a CHANGELOG section's lines as [{"kind", "items"}], without the kinds that have none."""
    items = {kind: [] for kind in KINDS.values()}
    kind = None
    in_bullet = False
    for line in section:
        bullet = re.match(r"^\s*[-*+] (.*)$", line)
        if line.startswith("#"):
            kind = KINDS.get(line.lstrip("#").strip().lower())
            in_bullet = False
        elif kind and bullet:
            items[kind].append(bullet.group(1).strip())
            in_bullet = True
        elif in_bullet and line[:1].isspace() and line.strip():
            items[kind][-1] += " " + line.strip()  # a wrapped line
        else:
            in_bullet = False
    return [{"kind": kind, "items": [plain(item) for item in found]} for kind, found in items.items() if found]


def read_badging(badging):
    """(version name, version code, minimum SDK) from the output of `aapt2 dump badging`."""
    package = re.search(r"^package: .*\bversionCode='(\d+)' versionName='([^']*)'", badging, re.MULTILINE)
    min_sdk = re.search(r"^(?:minS|s)dkVersion:'(\d+)'", badging, re.MULTILINE)
    if not package or not min_sdk:
        raise UpdateFileError("aapt2 names no version or minimum SDK for the universal APK")
    return package.group(2), int(package.group(1)), int(min_sdk.group(1))


def expected_version_code(version):
    """What docs/RELEASE.md gives the universal APK, only to check the APK's own version code against."""
    match = re.match(r"^(\d+)\.(\d+)\.(\d+)(?:-[0-9A-Za-z.-]+)?$", version)
    if not match:
        raise UpdateFileError(f"{version} is not a version of the form X.Y.Z or X.Y.Z-suffix")
    major, minor, patch = (int(part) for part in match.groups())
    return major * 1_000_000 + minor * 10_000 + patch * 100


def check_version(version, version_name, version_code):
    expected = expected_version_code(version)
    if (version_name, version_code) != (version, expected):
        raise UpdateFileError(
            f"The universal APK is {version_name} ({version_code}), but {version} has the version code {expected}"
        )


def read_files(version, dist):
    """The release's 8 APKs in [dist], which must hold these and no other."""
    expected = {asset_name(version, abi, flavor): (flavor, abi) for flavor in FLAVORS for abi in ABIS}
    found = {path.name for path in dist.glob("*.apk")}
    problems = [f"{name} is missing" for name in expected if name not in found]
    problems += [f"{name} is unexpected" for name in sorted(found - expected.keys())]
    if problems:
        raise UpdateFileError("; ".join(problems))
    return [
        {
            "flavor": flavor,
            "abi": abi,
            "name": name,
            "size": (dist / name).stat().st_size,
            "sha256": sha256_of(dist / name),
        }
        for name, (flavor, abi) in expected.items()
    ]


def encode(document):
    """The file's bytes, under SIZE_LIMIT: the last notes make room when there are too many."""
    while True:
        data = (json.dumps(document, ensure_ascii=False, indent=2) + "\n").encode()
        notes = document["notes"]
        if len(data) < SIZE_LIMIT or not notes:
            return data
        shorter = {**notes[-1], "items": notes[-1]["items"][:-1]}
        document = {**document, "notes": notes[:-1] + ([shorter] if shorter["items"] else [])}


def newest_aapt2(environment):
    sdk = environment.get("ANDROID_HOME") or environment.get("ANDROID_SDK_ROOT")
    tools = Path(sdk, "build-tools").glob("*/aapt2") if sdk else []
    versions = [(tuple(int(part) for part in re.findall(r"\d+", path.parent.name)), path) for path in tools]
    if not versions:
        raise UpdateFileError("No build-tools with aapt2 under ANDROID_HOME")
    return max(versions)[1]


def dump_badging(aapt2, apk):
    result = subprocess.run([aapt2, "dump", "badging", apk], capture_output=True, text=True)
    if result.returncode != 0:
        raise UpdateFileError(f"aapt2 cannot read {apk.name}: {result.stderr.strip()}")
    return result.stdout


def update_file(version, dist, changelog, badging, today=None):
    """The bytes of update.json; [badging] gives the output of `aapt2 dump badging` for an APK's path."""
    files = read_files(version, dist)
    version_name, version_code, min_sdk = read_badging(badging(dist / asset_name(version, "universal", "foss")))
    check_version(version, version_name, version_code)
    _, date, section = changelog_section(changelog, version)
    return encode(
        {
            "format": FORMAT,
            "versionName": version_name,
            "versionCode": version_code,
            "minSdk": min_sdk,
            "date": (date or today or datetime.date.today()).isoformat(),
            "notes": read_notes(section),
            "files": files,
        }
    )


def main(argv=None, environment=None):
    parser = argparse.ArgumentParser(description="Writes the update file of a release.")
    parser.add_argument("--version", required=True)
    parser.add_argument("--dist", required=True, type=Path)
    parser.add_argument("--changelog", required=True, type=Path)
    parser.add_argument("--aapt2", type=Path)
    options = parser.parse_args(argv)
    try:
        aapt2 = options.aapt2 or newest_aapt2(os.environ if environment is None else environment)
        changelog = options.changelog.read_text(encoding="utf-8")
        data = update_file(options.version, options.dist, changelog, lambda apk: dump_badging(aapt2, apk))
    except UpdateFileError as error:
        print(f"::error::{error}")
        return 1
    (options.dist / "update.json").write_bytes(data)
    print(data.decode(), end="")
    return 0


if __name__ == "__main__":
    sys.exit(main())
