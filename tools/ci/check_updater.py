#!/usr/bin/env python3
"""Checks which APKs of a release hold the in-app updater, before it is published (docs/RELEASE.md, "In-app updates").

    check_updater.py --version 2.10.0 --dist dist --stores stores [--aapt2 <path>]

The 8 APKs of the GitHub release in --dist must request UPDATE_PACKAGES_WITHOUT_USER_ACTION: without the updater their
users would never hear of another release. The 2 APKs for app stores in --stores must not: the stores forbid it.
Exits 1 when an APK is on the wrong side, missing or unexpected. The standard library is all it needs, and aapt2 from
the newest build-tools under ANDROID_HOME.
"""

import argparse
import os
import re
import subprocess
import sys
from pathlib import Path

from telegram_publish import asset_name
from update_file import ABIS, FLAVORS, UpdateFileError, newest_aapt2

PERMISSION = "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION"
STORES = ("appgallery", "galaxy-store")


def requested_permissions(dump):
    """The permissions an APK requests, from the output of `aapt2 dump permissions`."""
    return set(re.findall(r"^uses-permission(?:-sdk-23)?: name='([^']+)'", dump, re.MULTILINE))


def dump_permissions(aapt2, apk):
    result = subprocess.run([aapt2, "dump", "permissions", apk], capture_output=True, text=True)
    if result.returncode != 0:
        raise UpdateFileError(f"aapt2 cannot read {apk.name}: {result.stderr.strip()}")
    return result.stdout


def problems(version, dist, stores, dump):
    """What is wrong with the release's APKs, one line each; [dump] gives `aapt2 dump permissions` for an APK's path."""
    github = {asset_name(version, abi, flavor) for flavor in FLAVORS for abi in ABIS}
    for_stores = {f"pingogram-{version}-{store}.apk" for store in STORES}
    found = []
    for directory, expected, updates_itself in ((dist, github, True), (stores, for_stores, False)):
        present = {path.name for path in directory.glob("*.apk")}
        found += [f"{name} is missing" for name in sorted(expected - present)]
        found += [f"{name} is unexpected" for name in sorted(present - expected)]
        for name in sorted(expected & present):
            permissions = requested_permissions(dump(directory / name))
            if not permissions:
                found.append(f"aapt2 names no permission of {name}, though Pingogram requests some")
            elif updates_itself and PERMISSION not in permissions:
                found.append(f"{name} has no updater: its users would never get another update")
            elif not updates_itself and PERMISSION in permissions:
                found.append(f"{name} holds the updater, which its store forbids")
    return found


def main(argv=None, environment=None):
    parser = argparse.ArgumentParser(description="Checks which APKs of a release hold the in-app updater.")
    parser.add_argument("--version", required=True)
    parser.add_argument("--dist", required=True, type=Path)
    parser.add_argument("--stores", required=True, type=Path)
    parser.add_argument("--aapt2", type=Path)
    options = parser.parse_args(argv)
    try:
        aapt2 = options.aapt2 or newest_aapt2(os.environ if environment is None else environment)
        found = problems(options.version, options.dist, options.stores, lambda apk: dump_permissions(aapt2, apk))
    except UpdateFileError as error:
        found = [str(error)]
    for problem in found:
        print(f"::error::{problem} (docs/RELEASE.md, In-app updates)")
    if not found:
        print(f"The {len(FLAVORS) * len(ABIS)} GitHub APKs hold the updater, the {len(STORES)} store APKs do not.")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
