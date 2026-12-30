"""Tests of check_updater.py: python3 -m unittest discover -s tools/ci -p 'test_*.py' (ci.yml runs them)."""

import io
import stat
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path

import check_updater as cu

VERSION = "2.10.0"
STORES = ("pingogram-2.10.0-appgallery.apk", "pingogram-2.10.0-galaxy-store.apk")


def dump(updater):
    """`aapt2 dump permissions` of an APK with or without the updater."""
    lines = [
        "package: dev.kyralabs.pingogram",
        "uses-permission: name='android.permission.INTERNET'",
        "uses-permission: name='android.permission.WRITE_EXTERNAL_STORAGE' maxSdkVersion='28'",
        "permission: dev.kyralabs.pingogram.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
    ]
    return "\n".join(lines + [f"uses-permission: name='{cu.PERMISSION}'"] * updater) + "\n"


class CheckUpdaterTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.dist = self.root / "dist"
        self.stores = self.root / "stores"
        self.dist.mkdir()
        self.stores.mkdir()
        for suffix in ("", "-gms"):
            for abi in ("arm64-v8a", "armeabi-v7a", "x86_64", "universal"):
                (self.dist / f"pingogram-{VERSION}-{abi}{suffix}.apk").write_text(dump(updater=True))
        for name in STORES:
            (self.stores / name).write_text(dump(updater=False))

    def problems(self):
        return cu.problems(VERSION, self.dist, self.stores, Path.read_text)

    def test_accepts_the_updater_in_the_github_apks_only(self):
        self.assertEqual([], self.problems())

    def test_names_every_github_apk_that_lost_the_updater(self):
        for apk in self.dist.glob("*.apk"):
            apk.write_text(dump(updater=False))
        found = self.problems()
        self.assertEqual(8, len(found))
        for problem in found:
            self.assertRegex(problem, r"^pingogram-2\.10\.0-\S+\.apk has no updater")

    def test_names_one_github_apk_that_lost_the_updater(self):
        (self.dist / "pingogram-2.10.0-x86_64-gms.apk").write_text(dump(updater=False))
        self.assertEqual(
            ["pingogram-2.10.0-x86_64-gms.apk has no updater: its users would never get another update"],
            self.problems(),
        )

    def test_refuses_the_updater_in_an_apk_for_a_store(self):
        for name in STORES:
            with self.subTest(name):
                (self.stores / name).write_text(dump(updater=True))
                self.assertEqual([f"{name} holds the updater, which its store forbids"], self.problems())
                (self.stores / name).write_text(dump(updater=False))

    def test_refuses_an_apk_whose_permissions_it_cannot_read(self):
        (self.stores / STORES[0]).write_text("package: dev.kyralabs.pingogram\n")
        self.assertIn("names no permission", self.problems()[0])

    def test_takes_no_other_permission_for_the_updaters(self):
        near = dump(updater=True).replace(cu.PERMISSION, cu.PERMISSION + "_LATER")
        (self.dist / "pingogram-2.10.0-universal.apk").write_text(near)
        self.assertEqual(1, len(self.problems()))

    def test_refuses_missing_and_unexpected_apks(self):
        (self.dist / "pingogram-2.10.0-universal.apk").unlink()
        (self.stores / STORES[1]).rename(self.dist / STORES[1])
        self.assertEqual(
            [
                "pingogram-2.10.0-universal.apk is missing",
                "pingogram-2.10.0-galaxy-store.apk is unexpected",
                "pingogram-2.10.0-galaxy-store.apk is missing",
            ],
            self.problems(),
        )

    def run_main(self, script):
        aapt2 = self.root / "aapt2"
        aapt2.write_text("#!/bin/sh\n" + script)
        aapt2.chmod(aapt2.stat().st_mode | stat.S_IXUSR)
        output = io.StringIO()
        arguments = ["--version", VERSION, "--dist", str(self.dist), "--stores", str(self.stores)]
        with redirect_stdout(output):
            code = cu.main([*arguments, "--aapt2", str(aapt2)])
        return code, output.getvalue()

    def test_asks_aapt2_for_each_apks_permissions(self):
        code, output = self.run_main('[ "$1 $2" = "dump permissions" ] && cat "$3"\n')
        self.assertEqual((0, "The 8 GitHub APKs hold the updater, the 2 store APKs do not.\n"), (code, output))

    def test_fails_with_an_error_for_each_problem(self):
        (self.stores / STORES[0]).write_text(dump(updater=True))
        code, output = self.run_main('cat "$3"\n')
        self.assertEqual(1, code)
        self.assertEqual(1, output.count("::error::"))
        self.assertIn(STORES[0], output)

    def test_fails_when_aapt2_cannot_read_an_apk(self):
        code, output = self.run_main("echo broken >&2; exit 1\n")
        self.assertEqual(1, code)
        self.assertIn("::error::aapt2 cannot read", output)


if __name__ == "__main__":
    unittest.main()
