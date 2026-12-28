package dev.kyralabs.pingogram.benchmark

import android.graphics.Point
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A message's floating menu opening and closing (`docs/PERFORMANCE.md` §9): the app's `openMessageMenu` section, from
 * the tap to the first frame that shows anything of the menu, with the wait for a second tap in it, and the frames both
 * ways. Each iteration taps one message of Saved Messages and closes its menu with back.
 *
 * It sends, reacts to, deletes and changes nothing. Needs a signed-in app on the device with the text "Message menu
 * benchmark" among the newest messages of Saved Messages, sent there once by the user.
 */
@RunWith(AndroidJUnit4::class)
class MessageMenuOpenBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun openCompilationNone() = open(CompilationMode.None())

    @Test
    fun openBaselineProfile() = open(CompilationMode.Partial(BaselineProfileMode.Require))

    @OptIn(ExperimentalMetricApi::class)
    private fun open(compilationMode: CompilationMode) {
        var message = Point()
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(TraceSectionMetric(OPEN_MESSAGE_MENU), FrameTimingMetric()),
            compilationMode = compilationMode,
            iterations = ITERATIONS,
            setupBlock = {
                pressHome()
                startApp()
                returnToChatList()
                openSavedMessages()
                showAllSavedMessages()
                message = keptMessage()
            },
        ) {
            openMessageActionsAt(message)
            closeMessageActions()
        }
    }
}

// :core:ui's MessageMenuTrace section.
private const val OPEN_MESSAGE_MENU = "openMessageMenu"

private const val ITERATIONS = 10
