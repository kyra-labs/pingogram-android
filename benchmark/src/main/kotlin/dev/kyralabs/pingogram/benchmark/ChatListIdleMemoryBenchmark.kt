package dev.kyralabs.pingogram.benchmark

import android.os.SystemClock
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The memory of the chat list left idle (`docs/PERFORMANCE.md` §1, "Memory, chat list idle"): the app started cold,
 * compiled speed-profile with its Baseline Profile, the chat list drawn, then left on screen for [IDLE_MILLIS] with
 * nothing touched. Then it reads `dumpsys meminfo`, as `docs/RELEASE.md` does by hand: TOTAL PSS, RSS and swap PSS,
 * the PSS of the Java heap, the native heap, code, graphics and System, and of graphics' `EGL mtrack` and `GL mtrack`
 * ([MeminfoMetric]). The total without graphics is budgeted; `compare.py` also fails a run more than 10% above the
 * device's baseline, as it does for times.
 *
 * That reading's Java heap holds whatever garbage is not collected yet, 18 to 35 MB from one start to the next. The
 * app collects its garbage while it answers `dumpsys meminfo`, after the system has read its memory, so a second
 * reading [COLLECTED_MILLIS] later has the Java heap without it. Only that figure is taken from the second reading, and
 * `compare.py` checks it in place of the first one's.
 */
@RunWith(AndroidJUnit4::class)
class ChatListIdleMemoryBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun idle() {
        val meminfo = MeminfoMetric()
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(meminfo),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
            startupMode = StartupMode.COLD,
            iterations = ITERATIONS,
            setupBlock = { pressHome() },
        ) {
            startActivityAndWait()
            waitForChatList()
            device.waitForIdle()
            SystemClock.sleep(IDLE_MILLIS)
            val idle = device.executeShellCommand(DUMPSYS)
            SystemClock.sleep(COLLECTED_MILLIS)
            meminfo.read(idle, afterGc = device.executeShellCommand(DUMPSYS))
        }
    }

    private companion object {
        /** The hand reading's wait: long enough for the start's work, the first pages and avatars, to settle. */
        const val IDLE_MILLIS = 10_000L

        /** The first reading's garbage collection gives its memory back within this; new garbage gathers after it. */
        const val COLLECTED_MILLIS = 1_000L
        const val DUMPSYS = "dumpsys meminfo $TARGET_PACKAGE"
        const val ITERATIONS = 5
    }
}
