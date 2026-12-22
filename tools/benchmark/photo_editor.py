#!/usr/bin/env python3
"""Runs the photo editor's benchmarks on a 50-megapixel photo of our own (docs/PERFORMANCE.md §9, ADR 0054 §6).

    python3 tools/benchmark/photo_editor.py        (Windows: py tools\\benchmark\\photo_editor.py)

It draws an 8160 x 6120 JPEG, as large a file as a phone's camera writes, pushes it to the phone's /data/local/tmp,
where no gallery looks, and runs PhotoEditorBenchmark (opening the editor and drawing, in the app) and
PhotoExportMemoryTest (the export's memory, in a test app of its own). Then it checks the results with compare.py.
The photo is removed from the phone at the end, also when a run fails or is stopped with Ctrl+C.

Run it with the phone connected and unlocked, in English, and a benchmarkRelease or nonMinifiedRelease of Pingogram
signed in. It sends no message: the photo gets as far as Saved Messages' attach preview.

Only the Python standard library; nothing is sent anywhere.
"""

import os
import random
import signal
import struct
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

WIDTH, HEIGHT = 8160, 6120

# Where the tests read the photo: BenchmarkPhotoProvider.kt and PhotoExportMemoryTest.kt name the same path.
PHONE_PHOTO = "/data/local/tmp/pingogram-benchmark-photo.jpg"

GRADLEW = os.path.join(ROOT, "gradlew.bat" if os.name == "nt" else "gradlew")
TEST_CLASS = "-Pandroid.testInstrumentationRunnerArguments.class="
RUNS = [
    [
        ":benchmark:connectedBenchmarkReleaseAndroidTest",
        # Without it, Gradle uninstalls Pingogram after the run and the next one starts signed out.
        "-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true",
        TEST_CLASS + "dev.kyralabs.pingogram.benchmark.PhotoEditorBenchmark",
    ],
    [
        ":core:data:connectedDebugAndroidTest",
        TEST_CLASS + "dev.kyralabs.pingogram.core.data.attachment.PhotoExportMemoryTest",
    ],
]
RESULTS = [
    os.path.join(ROOT, module, "build", "outputs", "connected_android_test_additional_output")
    for module in ("benchmark", os.path.join("core", "data"))
]


# --- The photo: a baseline JPEG written straight as coefficients, so 50 megapixels take seconds, not minutes. ---

# One Huffman table each for the DC sizes (4-bit codes) and the AC symbols (5-bit codes): the end of a block, then
# every run of 0 to 4 zeros before a value of 1 to 5 bits.
DC_SYMBOLS = list(range(12))
AC_SYMBOLS = [0] + [run << 4 | size for run in range(5) for size in range(1, 6)]
AC_CODES = {symbol: format(code, "05b") for code, symbol in enumerate(AC_SYMBOLS)}

# Every coefficient is divided by 8, so a block's DC value is its mean brightness.
QUANTIZER = 8


def value_bits(value):
    """How JPEG writes [value] after its size: as it is, or a negative one less one, in as many bits as it has."""
    size = abs(value).bit_length()
    return format(value if value > 0 else value + (1 << size) - 1, "0%db" % size) if size else ""


def dc_bits(difference):
    return format(abs(difference).bit_length(), "04b") + value_bits(difference)


def texture(rng, count, strength):
    """A block's detail as bits: [count] random coefficients, weaker the finer they are, and the end of the block."""
    bits, position = [], 0
    for _ in range(count):
        run = rng.choice((0, 0, 0, 1, 1, 2))
        position += run + 1
        limit = max(1, min(31, round(strength / position)))
        value = rng.choice((-1, 1)) * rng.randint(1, limit)
        bits.append(AC_CODES[run << 4 | abs(value).bit_length()] + value_bits(value))
    return "".join(bits) + AC_CODES[0]


def segment(marker, payload):
    return struct.pack(">BBH", 0xFF, marker, len(payload) + 2) + payload


def huffman_table(identifier, code_length, symbols):
    counts = [len(symbols) if length == code_length else 0 for length in range(1, 17)]
    return bytes([identifier] + counts + symbols)


def wave(rng, length, low, high, step):
    """[length] levels drifting between [low] and [high], each at most [step] from the one before."""
    levels, level = [], (low + high) // 2
    for _ in range(length):
        level = min(high, max(low, level + rng.randint(-step, step)))
        levels.append(level)
    return levels


def write_photo(path, width=WIDTH, height=HEIGHT):
    """Writes a [width] x [height] JPEG of soft colours and fine detail to [path], the same one every time."""
    rng = random.Random(54)
    columns, rows = -(-width // 16), -(-height // 16)
    fine = [texture(rng, 14, 24) for _ in range(512)]
    soft = [texture(rng, 3, 6) for _ in range(64)]
    differences = {value: dc_bits(value) for value in range(-255, 256)}
    across, down = wave(rng, 2 * columns, -50, 50, 3), wave(rng, 2 * rows, -50, 50, 3)
    tints = [(wave(rng, columns, -25, 25, 1), wave(rng, rows, -25, 25, 1)) for _ in range(2)]
    # 4:2:0, as cameras write: four blocks of brightness and one of each colour for every 16 x 16 pixels.
    components = bytes([1, 0x22, 0, 2, 0x11, 0, 3, 0x11, 0])
    with open(path, "wb") as out:
        out.write(b"\xff\xd8")
        out.write(segment(0xE0, b"JFIF\0\x01\x01\0\0\x01\0\x01\0\0"))
        out.write(segment(0xDB, bytes([0] + [QUANTIZER] * 64)))
        out.write(segment(0xC0, struct.pack(">BHHB", 8, height, width, 3) + components))
        out.write(segment(0xC4, huffman_table(0x00, 4, DC_SYMBOLS) + huffman_table(0x10, 5, AC_SYMBOLS)))
        out.write(segment(0xDD, struct.pack(">H", columns)))
        out.write(segment(0xDA, bytes([3, 1, 0, 2, 0, 3, 0, 0, 63, 0])))
        for row in range(rows):
            # Each row of blocks is a restart interval of its own: it starts on a byte, its differences from zero.
            bits, before, tint_before = [], 0, [0, 0]
            details = iter(rng.choices(fine, k=4 * columns))
            tint_details = iter(rng.choices(soft, k=2 * columns))
            for column in range(columns):
                for y in (2 * row, 2 * row + 1):
                    for x in (2 * column, 2 * column + 1):
                        level = across[x] + down[y]
                        bits += differences[level - before], next(details)
                        before = level
                for index, (tint_across, tint_down) in enumerate(tints):
                    level = tint_across[column] + tint_down[row]
                    bits += differences[level - tint_before[index]], next(tint_details)
                    tint_before[index] = level
            data = "".join(bits)
            data += "1" * (-len(data) % 8)
            out.write(int(data, 2).to_bytes(len(data) // 8, "big").replace(b"\xff", b"\xff\x00"))
            out.write(bytes([0xFF, 0xD0 + row % 8 if row < rows - 1 else 0xD9]))


# --- The run. ---


def adb(*arguments):
    """Runs adb and says whether it succeeded: with one phone connected, or the one ANDROID_SERIAL names."""
    return subprocess.call(["adb", *arguments]) == 0


def gradle(*arguments):
    return subprocess.call([GRADLEW, *arguments], cwd=ROOT) == 0


def remove_photo():
    """Removes the photo from the phone and says whether it is gone."""
    # A second Ctrl+C must not stop the removal.
    signal.signal(signal.SIGINT, signal.SIG_IGN)
    removed = adb("shell", "rm", "-f", PHONE_PHOTO)
    signal.signal(signal.SIGINT, signal.default_int_handler)
    if removed:
        print("\nThe photo is removed from the phone.")
    else:
        command = "adb shell rm -f " + PHONE_PHOTO
        print("\nThe photo is STILL ON THE PHONE. Connect it, then run:\n  " + command, file=sys.stderr)
    return removed


def main():
    # Stopped from outside, it still removes the photo.
    signal.signal(signal.SIGTERM, lambda *_: sys.exit(1))
    with tempfile.TemporaryDirectory() as directory:
        photo = os.path.join(directory, "photo.jpg")
        print("Drawing an %d x %d photo." % (WIDTH, HEIGHT))
        write_photo(photo)
        try:
            if not adb("push", photo, PHONE_PHOTO):
                sys.exit("The photo could not be pushed: is one phone connected, with USB debugging allowed?")
            # The second run is worth its result where the first one fails.
            passed = [gradle(*run) for run in RUNS]
        finally:
            removed = remove_photo()
    if not all(passed):
        print("\nA run failed: its report is named above.", file=sys.stderr)
    # Not a failed run's: they could be an earlier run's.
    results = [path for path, ok in zip(RESULTS, passed) if ok]
    if not results:
        return 1
    print("\nResults (send back the *-benchmarkData.json files): %s" % "\n  ".join([""] + results))
    compared = subprocess.call([sys.executable, os.path.join(ROOT, "tools", "benchmark", "compare.py"), *results])
    return compared if all(passed) and removed else 1


if __name__ == "__main__":
    sys.exit(main())
