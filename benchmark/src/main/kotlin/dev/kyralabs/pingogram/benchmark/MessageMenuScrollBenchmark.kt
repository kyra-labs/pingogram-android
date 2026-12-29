package dev.kyralabs.pingogram.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Frame times while a message longer than the screen scrolls under its open menu, the conversation scrolling with it
 * behind the blur (`docs/PERFORMANCE.md` §9). Each test sends one long text to Saved Messages, the one chat the
 * benchmarks open, and deletes it at its end. Needs a signed-in app on the device.
 */
@RunWith(AndroidJUnit4::class)
class MessageMenuScrollBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    /** How the text starts, set right before it is sent, or null before that. */
    private var sent: String? = null

    @Test
    fun scrollCompilationNone() = scroll(CompilationMode.None())

    @Test
    fun scrollBaselineProfile() = scroll(CompilationMode.Partial(BaselineProfileMode.Require))

    @After
    fun deleteText() {
        val text = sent ?: return
        MacrobenchmarkScope(TARGET_PACKAGE, launchWithClearTask = true).run {
            openChat()
            deleteMessage(text)
        }
    }

    private fun scroll(compilationMode: CompilationMode) {
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = compilationMode,
            iterations = ITERATIONS,
            setupBlock = {
                openChat()
                openMessageActions(sent ?: sendText())
            },
        ) {
            scrollUnderMessageActions()
        }
    }

    /** Sends the text, known to [deleteText] before it goes out: a run that fails right after still deletes it. */
    private fun MacrobenchmarkScope.sendText(): String {
        val text = typeLongText()
        sent = text
        sendTyped(text)
        return text
    }

    private fun MacrobenchmarkScope.openChat() {
        coldStart()
        openSavedMessages()
        showAllSavedMessages()
    }
}

private const val ITERATIONS = 5
