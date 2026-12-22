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
            meminfo.read(device.executeShellCommand("dumpsys meminfo $TARGET_PACKAGE"))
        }
    }

    private companion object {
        /** The hand reading's wait: long enough for the start's work, the first pages and avatars, to settle. */
        const val IDLE_MILLIS = 10_000L
        const val ITERATIONS = 5
    }
}
