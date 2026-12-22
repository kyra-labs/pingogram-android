import contextlib
import io
import os
import struct
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "benchmark"))

import photo_editor  # noqa: E402

REMOVE = ["adb", "shell", "rm", "-f", photo_editor.PHONE_PHOTO]


def segments(data):
    """The marker segments of the JPEG [data] up to its picture as {marker: payload}, and the picture's bytes."""
    found, position = {}, 2
    while 0xDA not in found:
        marker, length = struct.unpack_from(">xBH", data, position)
        found[marker] = data[position + 4 : position + 2 + length]
        position += 2 + length
    return found, data[position:]


class PhotoTest(unittest.TestCase):
    def test_the_photo_is_a_jpeg_of_its_size_with_a_restart_after_each_row_of_blocks(self):
        with tempfile.TemporaryDirectory() as directory:
            path = os.path.join(directory, "photo.jpg")
            photo_editor.write_photo(path, width=70, height=40)
            with open(path, "rb") as f:
                data = f.read()

        header, picture = segments(data)

        self.assertEqual(b"\xff\xd8", data[:2])
        self.assertEqual((8, 40, 70, 3), struct.unpack_from(">BHHB", header[0xC0]))
        self.assertEqual((5,), struct.unpack(">H", header[0xDD]))
        # Three rows of 16 x 16 blocks: two restarts, then the end. Any other 0xFF is data, followed by a zero.
        markers = [after for before, after in zip(picture, picture[1:]) if before == 0xFF and after != 0]
        self.assertEqual([0xD0, 0xD1, 0xD9], markers)

    def test_values_are_written_as_jpeg_writes_them(self):
        self.assertEqual(["", "1", "0", "101", "010"], [photo_editor.value_bits(v) for v in (0, 1, -1, 5, -5)])

    def test_the_photo_is_as_large_as_a_50_megapixel_camera_writes(self):
        self.assertEqual((8160, 6120), (photo_editor.WIDTH, photo_editor.HEIGHT))


class RunTest(unittest.TestCase):
    """The run with adb, Gradle and compare.py replaced: [calls] holds what it ran, in order."""

    def run_main(self, answer):
        self.calls = []

        def call(command, **_):
            self.calls.append(command)
            return answer(command)

        output = io.StringIO()
        with (
            mock.patch.object(photo_editor.subprocess, "call", call),
            mock.patch.object(photo_editor, "write_photo"),
            mock.patch.object(photo_editor.signal, "signal"),
            contextlib.redirect_stdout(output),
            contextlib.redirect_stderr(output),
        ):
            try:
                return photo_editor.main(), output.getvalue()
            except (KeyboardInterrupt, SystemExit) as stopped:
                return stopped, output.getvalue()

    def gradle_runs(self):
        return [command for command in self.calls if command[0] == photo_editor.GRADLEW]

    def test_both_runs_happen_while_the_photo_is_on_the_phone(self):
        self.run_main(lambda command: 0)

        self.assertEqual("push", self.calls[0][1])
        self.assertEqual(2, len(self.gradle_runs()))
        self.assertEqual(REMOVE, self.calls[3])

    def test_the_photo_is_removed_when_the_runs_fail_and_the_script_fails(self):
        result, _ = self.run_main(lambda command: int(command[0] == photo_editor.GRADLEW))

        self.assertEqual(2, len(self.gradle_runs()))
        self.assertEqual(REMOVE, self.calls[3])
        self.assertEqual(1, result)

    def test_the_photo_is_removed_when_the_run_is_stopped(self):
        def answer(command):
            if command[0] == photo_editor.GRADLEW:
                raise KeyboardInterrupt
            return 0

        result, _ = self.run_main(answer)

        self.assertIsInstance(result, KeyboardInterrupt)
        self.assertEqual(REMOVE, self.calls[-1])

    def test_a_push_that_fails_runs_nothing_and_removes_what_it_wrote(self):
        result, _ = self.run_main(lambda command: int(command[1] == "push"))

        self.assertIsInstance(result, SystemExit)
        self.assertEqual([], self.gradle_runs())
        self.assertEqual(REMOVE, self.calls[-1])

    def test_a_photo_that_could_not_be_removed_is_said_with_the_command_that_does(self):
        result, output = self.run_main(lambda command: int(command == REMOVE))

        self.assertEqual(1, result)
        self.assertIn("STILL ON THE PHONE", output)
        self.assertIn(" ".join(REMOVE), output)


class SamePathTest(unittest.TestCase):
    def test_the_tests_read_the_photo_where_the_script_puts_it(self):
        for path in (
            "benchmark/src/main/kotlin/dev/kyralabs/pingogram/benchmark/BenchmarkPhotoProvider.kt",
            "core/data/src/androidTest/kotlin/dev/kyralabs/pingogram/core/data/attachment/PhotoExportMemoryTest.kt",
        ):
            with open(os.path.join(photo_editor.ROOT, path), encoding="utf-8") as f:
                self.assertIn('"%s"' % photo_editor.PHONE_PHOTO, f.read(), path)


if __name__ == "__main__":
    unittest.main()
