package dev.kyralabs.pingogram.benchmark

import android.os.SystemClock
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
 * Going back from a conversation to the chat list (`docs/adr/0049-chat-list-under-the-conversation.md`, Measurement):
 * the app's `closeChat` trace section, from the committed back press until the chat list has drawn its first frame,
 * the `closeChat.teardown` section, the conversation's disposal once the way back has ended, and the frames of both.
 * Each iteration opens Saved Messages, the one chat the benchmarks open, outside the measurement, then presses back.
 * Needs a signed-in app on the device (`docs/PERFORMANCE.md` §9). It has no budget: the owner records its baseline
 * from the Galaxy S24 Ultra.
 *
 * This is the idle case. The ADR's busy case (messages arriving in other chats while the conversation is open) never
 * sends from the owner's accounts: it uses fake data, a fake client emitting updates for other chats, or on the
 * owner's phone groups the account is already in that are naturally active, only reading.
 */
@RunWith(AndroidJUnit4::class)
class CloseChatBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun closeChatCompilationNone() = closeChat(CompilationMode.None())

    @Test
    fun closeChatBaselineProfile() = closeChat(CompilationMode.Partial(BaselineProfileMode.Require))

    @OptIn(ExperimentalMetricApi::class)
    private fun closeChat(compilationMode: CompilationMode) {
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics =
                listOf(TraceSectionMetric(CLOSE_CHAT), TraceSectionMetric(CLOSE_CHAT_TEARDOWN), FrameTimingMetric()),
            compilationMode = compilationMode,
            iterations = ITERATIONS,
            setupBlock = {
                pressHome()
                startActivityAndWait()
                returnToChatList()
                openSavedMessages()
                device.waitForIdle()
            },
        ) {
            device.pressBack()
            waitForChatList()
            device.waitForIdle()
            // The teardown waits for a still list, at most :core:ui's COVER_TEARDOWN_TIMEOUT_MILLIS.
            SystemClock.sleep(TEARDOWN_WAIT_MILLIS)
        }
    }
}

// :core:ui's CloseChatTrace.SECTION and CloseChatTrace.TEARDOWN.
private const val CLOSE_CHAT = "closeChat"
private const val CLOSE_CHAT_TEARDOWN = "closeChat.teardown"

/** Longer than the longest wait for the teardown, so each iteration's trace holds it. */
private const val TEARDOWN_WAIT_MILLIS = 3_500L

private const val ITERATIONS = 10
