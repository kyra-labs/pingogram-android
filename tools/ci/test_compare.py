import contextlib
import io
import json
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "benchmark"))

import compare  # noqa: E402


def scroll(overruns):
    """A scrolling benchmark whose frames were [overruns] ms late, in one run."""
    return {"sampledMetrics": {"frameOverrunMs": {"P90": 0.0, "runs": [overruns]}}}


def idle(rss_anon_kb):
    """The idle chat list's memory benchmark, its anonymous RSS [rss_anon_kb] kB at the end of each run."""
    return {"metrics": {"memoryRssAnonLastKb": {"median": rss_anon_kb}, "memoryHeapSizeLastKb": {"median": 20000.0}}}


IDLE = "ChatListIdleMemoryBenchmark.idle"
AFTER_GC = "meminfoJavaHeapAfterGcPssKb.median"
FIRST_READ = "meminfoJavaHeapPssKb.median"


class CompareTest(unittest.TestCase):
    def test_stutter_counts_the_frames_more_than_16_ms_late(self):
        values = compare.flatten(scroll([-3.0, 0.5, 8.0, 16.0, 16.5, 40.0, -1.0, 2.0]))

        self.assertEqual(25.0, values["frameOverrunMs.stutterPercent"])
        self.assertEqual(75.0, values["frameOverrunMs.latePercent"])

    def test_stutter_over_its_budget_is_a_miss_and_late_frames_are_not(self):
        benchmarks = {"ConversationScrollBenchmark.scroll": compare.flatten(scroll([1.0] * 99 + [20.0]))}
        budgets = {"ConversationScrollBenchmark.*": {"frameOverrunMs.stutterPercent": 0.5}}

        misses = compare.check_budgets(benchmarks, budgets)

        self.assertEqual(
            ["ConversationScrollBenchmark.scroll: frameOverrunMs.stutterPercent is 1.0, budget 0.5"], misses
        )

    def test_stutter_within_its_budget_is_no_miss_however_many_frames_are_late(self):
        benchmarks = {"ChatListScrollBenchmark.scroll": compare.flatten(scroll([1.0] * 999 + [20.0]))}
        budgets = {"ChatListScrollBenchmark.*": {"frameOverrunMs.stutterPercent": 0.5}}

        self.assertEqual([], compare.check_budgets(benchmarks, budgets))

    def test_late_and_stutter_shares_are_printed_and_never_compared_as_times(self):
        benchmarks = {"ChatListScrollBenchmark.scroll": compare.flatten(scroll([1.0, 20.0]))}

        self.assertEqual(
            ["ChatListScrollBenchmark.scroll: 100.0% late, 50.00% stutter (> 16 ms late)"],
            compare.frame_lines(benchmarks),
        )
        self.assertFalse(compare.is_time("frameOverrunMs.stutterPercent"))

    def test_memory_more_than_10_percent_above_the_baseline_is_a_regression(self):
        baseline = {"benchmarks": {"ChatListIdleMemoryBenchmark.idle": compare.flatten(idle(100000.0))}}
        run = {"ChatListIdleMemoryBenchmark.idle": compare.flatten(idle(112000.0))}

        regressions, compared = compare.check_regressions(run, baseline)

        self.assertEqual(
            ["ChatListIdleMemoryBenchmark.idle: memoryRssAnonLastKb.median 100000.0 -> 112000.0 (+12%)"],
            regressions,
        )
        self.assertEqual(2, len(compared))

    def test_memory_within_10_percent_of_the_baseline_is_no_regression(self):
        baseline = {"benchmarks": {"ChatListIdleMemoryBenchmark.idle": compare.flatten(idle(100000.0))}}
        run = {"ChatListIdleMemoryBenchmark.idle": compare.flatten(idle(108000.0))}

        self.assertEqual([], compare.check_regressions(run, baseline)[0])
        self.assertTrue(compare.is_memory("memoryRssAnonLastKb.median"))
        self.assertFalse(compare.is_memory("timeToInitialDisplayMs.median"))

    def test_the_java_heap_is_checked_as_read_after_a_garbage_collection(self):
        baseline = {"benchmarks": {IDLE: {AFTER_GC: 10000.0, FIRST_READ: 20000.0}}}

        def regressions(after_gc):
            return compare.check_regressions({IDLE: {AFTER_GC: after_gc, FIRST_READ: 20000.0}}, baseline)[0]

        self.assertEqual([], regressions(10900.0))
        self.assertEqual([IDLE + ": " + AFTER_GC + " 10000.0 -> 11100.0 (+11%)"], regressions(11100.0))

    def test_the_java_heap_as_first_read_is_printed_and_never_a_regression(self):
        baseline = {"benchmarks": {IDLE: {AFTER_GC: 10000.0, FIRST_READ: 20000.0}}}
        run = {IDLE: {AFTER_GC: 10000.0, FIRST_READ: 40000.0}}

        regressions, compared = compare.check_regressions(run, baseline)

        self.assertEqual([], regressions)
        self.assertIn(IDLE + ": " + FIRST_READ + " 20000.0 -> 40000.0 (+100%) (reported, not checked)", compared)

    def test_every_other_memory_row_of_the_repository_baseline_is_still_checked(self):
        baseline = repository_baseline()
        recorded = baseline["benchmarks"][IDLE]
        self.assertGreater(len(recorded), 2)
        self.assertIn(AFTER_GC, recorded)

        for key in recorded:
            run = {IDLE: dict(recorded, **{key: recorded[key] * 1.11})}
            regressions = compare.check_regressions(run, baseline)[0]
            self.assertEqual(0 if key == FIRST_READ else 1, len(regressions), key)

    def test_mains_java_heap_of_2026_12_23_passes_against_the_v2_8_0_baseline(self):
        baseline = {"benchmarks": {IDLE: {AFTER_GC: 15924.0, FIRST_READ: 21884.0}}}
        run = {IDLE: {AFTER_GC: 16444.0, FIRST_READ: 30400.0}}

        regressions, compared = compare.check_regressions(run, baseline)

        self.assertEqual([], regressions)
        self.assertEqual([], compare.unchecked_java_heap(run, baseline))
        self.assertIn(IDLE + ": " + AFTER_GC + " 15924.0 -> 16444.0 (+3%)", compared)

    def test_a_java_heap_figure_missing_from_the_run_or_the_baseline_is_named(self):
        both = {AFTER_GC: 10000.0, FIRST_READ: 20000.0}
        old = {FIRST_READ: 20000.0}

        def lines(run, *baseline):
            return compare.unchecked_java_heap({IDLE: run}, *[{"benchmarks": b} for b in baseline])

        missing = IDLE + ": " + AFTER_GC + " is missing from the "
        self.assertEqual([], lines(both, {IDLE: both}))
        self.assertEqual([missing + "run"], lines(old, {IDLE: both}))
        self.assertEqual([missing + "run"], lines({}, {IDLE: both}))
        self.assertEqual([missing + "baseline"], lines(both, {IDLE: old}))
        self.assertEqual([missing + "baseline"], lines(both, {}))
        self.assertEqual([missing + "run and the baseline"], lines(old, {IDLE: old}))
        self.assertEqual([missing + "run"], lines(old))
        self.assertEqual([], lines(both))

    def test_a_run_without_the_idle_chat_list_needs_no_java_heap_figure(self):
        run = {"StartupBenchmark.coldStartupBaselineProfile": {"timeToFullDisplayMs.median": 900.0}}

        self.assertEqual([], compare.unchecked_java_heap(run, repository_baseline()))

    def test_a_missing_java_heap_figure_fails_the_run_and_is_printed(self):
        both = {AFTER_GC: 10000.0, FIRST_READ: 20000.0}
        old = {FIRST_READ: 20000.0}

        self.assertEqual(0, run_compare(both, both)[0])
        for run, baseline in ((old, both), (both, old), (old, old)):
            code, printed = run_compare(run, baseline)
            self.assertEqual(1, code)
            self.assertIn(AFTER_GC + " is missing from the ", printed)
            self.assertNotIn("No regression", printed)

    def test_a_run_without_the_java_heap_figure_does_not_become_a_baseline_unnoticed(self):
        self.assertEqual(0, run_compare({AFTER_GC: 10000.0, FIRST_READ: 20000.0}, None)[0])

        code, printed = run_compare({FIRST_READ: 20000.0}, None)

        self.assertEqual(1, code)
        self.assertIn(AFTER_GC + " is missing from the run", printed)

    def test_the_repository_budgets_hold_the_idle_chat_list_without_graphics(self):
        test = "ChatListIdleMemoryBenchmark.idle"
        budgets = {test: repository_budgets()[test]}

        def misses(without_graphics_kb):
            figures = {"meminfoPssWithoutGraphicsKb": {"median": without_graphics_kb}}
            return compare.check_budgets({test: compare.flatten({"metrics": figures})}, budgets)

        self.assertEqual([], misses(165000.0))
        self.assertEqual(1, len(misses(165001.0)))

    def test_the_repository_budgets_hold_stutter_not_late_frames(self):
        budgets = repository_budgets()
        for scroll_class in ("ConversationScrollBenchmark", "ChatListScrollBenchmark"):
            for mode in ("BaselineProfile", "CompilationNone"):
                pattern = "%s.*%s" % (scroll_class, mode)
                self.assertEqual(0.5, budgets[pattern]["frameOverrunMs.stutterPercent"])
                self.assertNotIn("frameOverrunMs.latePercent", budgets[pattern])

    def test_each_compilation_mode_is_checked_against_its_own_budgets_only(self):
        budgets = {
            "ChatListScrollBenchmark.*BaselineProfile": {"frameDurationCpuMs.P90": 8},
            "ChatListScrollBenchmark.*CompilationNone": {"frameDurationCpuMs.P90": 11},
        }
        benchmarks = {
            "ChatListScrollBenchmark.scrollBaselineProfile": {"frameDurationCpuMs.P90": 9.0},
            "ChatListScrollBenchmark.scrollCompilationNone": {"frameDurationCpuMs.P90": 9.0},
        }

        self.assertEqual(
            ["ChatListScrollBenchmark.scrollBaselineProfile: frameDurationCpuMs.P90 is 9.0, budget 8"],
            compare.check_budgets(benchmarks, budgets),
        )

    def test_no_compilation_none_budget_is_stricter_than_the_profiled_builds(self):
        budgets = repository_budgets()
        for pattern, limits in budgets.items():
            if not pattern.endswith("CompilationNone"):
                continue
            profiled = budgets[pattern[: -len("CompilationNone")] + "BaselineProfile"]
            self.assertEqual(sorted(profiled), sorted(limits), pattern)
            for key, limit in limits.items():
                self.assertGreaterEqual(limit, profiled[key], "%s %s" % (pattern, key))

    def test_a_test_of_a_budgeted_class_that_matches_no_key_is_reported(self):
        budgets = {"_comment": "", "StartupBenchmark.coldStartupBaselineProfile": {"timeToFullDisplayMs.median": 1200}}
        benchmarks = {
            "StartupBenchmark.coldStartupBaselineProfile": {},
            "StartupBenchmark.coldStartBaselineProfile": {},
            "OpenMediaBenchmark.openMediaBaselineProfile": {},
        }

        self.assertEqual(["StartupBenchmark.coldStartBaselineProfile"], compare.unbudgeted(benchmarks, budgets))

    def test_a_baseline_file_is_read_as_a_run(self):
        startup = {"StartupBenchmark.coldStartupBaselineProfile": {}}
        baseline = {"device": "phone", "commit": "v1", "benchmarks": startup}
        with tempfile.NamedTemporaryFile("w", suffix=".json", delete=False, encoding="utf-8") as f:
            json.dump(baseline, f)
        try:
            benchmarks, devices = compare.read_run([f.name])
        finally:
            os.remove(f.name)

        self.assertEqual(["StartupBenchmark.coldStartupBaselineProfile"], list(benchmarks))
        self.assertEqual(["phone"], devices)


def run_compare(figures, baseline_figures):
    """compare.py on a run of the idle chat list with [figures], without budgets: its exit code and what it printed.
    Against a baseline with [baseline_figures], or, where they are None, writing the run as a baseline."""
    with tempfile.TemporaryDirectory() as directory:

        def written(name, content):
            path = os.path.join(directory, name)
            with open(path, "w", encoding="utf-8") as f:
                json.dump(content, f)
            return path

        args = [written("run.json", {"device": "phone", "benchmarks": {IDLE: figures}})]
        args += ["--budgets", written("budgets.json", {})]
        if baseline_figures is None:
            args += ["--write-baseline", os.path.join(directory, "new.json")]
        else:
            baseline = {"device": "phone", "commit": "v1", "benchmarks": {IDLE: baseline_figures}}
            args += ["--baseline", written("baseline.json", baseline)]
        printed = io.StringIO()
        with contextlib.redirect_stdout(printed):
            code = compare.main(args)
    return code, printed.getvalue()


def repository_baseline():
    """The recorded baseline of the owner's phone."""
    with open(os.path.join(compare.BASELINES, "galaxy-s24-ultra.json"), encoding="utf-8") as f:
        return json.load(f)


def repository_budgets():
    """benchmark/budgets.json, as the CI checks it."""
    with open(compare.DEFAULT_BUDGETS, encoding="utf-8") as f:
        return json.load(f)


if __name__ == "__main__":
    unittest.main()
