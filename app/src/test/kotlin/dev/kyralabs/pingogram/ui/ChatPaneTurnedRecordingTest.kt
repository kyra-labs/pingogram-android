package dev.kyralabs.pingogram.ui

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTouchInput
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import dev.kyralabs.pingogram.feature.chat.R as ChatR

/**
 * The phone turned while a voice message is being recorded: the recording is there after it, locked and paused, sent
 * or deleted only by the user. The video message is in `feature:chat`'s `RecordingMovedTest`: its camera needs a
 * device.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
class ChatPaneTurnedRecordingTest : ChatPaneHarness() {
    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Test
    fun `held, with the touch taken away by the system as the phone turns, it waits to be sent`() {
        record()

        composeRule.onNode(microphone).performTouchInput { cancel() }
        turn(ON_ITS_SIDE)

        assertWaits()
        click(send)
        composeRule.waitUntil("it is sent", TIMEOUT_MILLIS) {
            composeRule.waitForIdle()
            sent().isNotEmpty()
        }
        val message = sent().single().inputMessageContent as TdApi.InputMessageVoiceNote
        assertEquals(SECONDS, message.voiceNote.duration)
    }

    @Test
    fun `held, with the finger still down after the turn, it waits to be deleted`() {
        record()

        turn(ON_ITS_SIDE)
        assertWaits()
        composeRule.onNode(send).performTouchInput { up() }

        assertWaits()
        click(hasContentDescription(string(ChatR.string.voice_delete)))
        awaitNoCopies()
        assertEquals(emptyList<Any>(), sent())
    }

    @Test
    fun `locked, it waits each way`() {
        record()
        composeRule.onNode(microphone).performTouchInput {
            moveBy(Offset(0f, -height * 2f))
            up()
        }
        await(hasContentDescription(string(ChatR.string.voice_pause)))

        listOf(ON_ITS_SIDE, UPRIGHT).forEach { window ->
            turn(window)
            assertWaits()
        }
    }

    /** Opens a chat and holds the microphone for [SECONDS], the finger still on it. */
    private fun record() {
        tdlib.on(TdApi.SendMessage::class, TdResult.Success(TdApiFixtures.message(chatId = ChatsScript.ADA)))
        start()
        open(ADA_TITLE)
        await(microphone)
        composeRule.onNode(microphone).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(HOLD_MILLIS)
        await(hasText(string(ChatR.string.voice_slide_to_cancel)))
        // Its time counts from when the recorder has started, off the main thread.
        composeRule.waitUntil("it is $SECONDS seconds long", TIMEOUT_MILLIS) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(STEP_MILLIS))
            shows(hasText("0:0$SECONDS"))
        }
    }

    private fun assertWaits() {
        await(send)
        await(hasContentDescription(string(ChatR.string.voice_resume)))
        assertEquals(emptyList<Any>(), sent())
        assertTrue("Its file is gone", copies().size == 1)
    }

    private fun sent() = tdlib.sent.filterIsInstance<TdApi.SendMessage>()

    private val microphone get() = hasContentDescription(string(ChatR.string.voice_record))
    private val send get() = hasContentDescription(string(ChatR.string.voice_send))

    private companion object {
        /** Longer than a tap, which switches the button to video messages. */
        const val HOLD_MILLIS = 300L
        const val SECONDS = 2
        const val STEP_MILLIS = 100L
    }
}
