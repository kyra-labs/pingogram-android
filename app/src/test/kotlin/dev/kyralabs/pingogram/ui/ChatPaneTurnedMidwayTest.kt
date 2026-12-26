package dev.kyralabs.pingogram.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.R
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import dev.kyralabs.pingogram.ui.ChatsScript.GRACE_TITLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.R as ChatR

/**
 * The phone turned while a chat is on its way in or out: the one open moves on as it is, the one closed is gone for
 * good, and its conversation is never taken for that of the next opening.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
class ChatPaneTurnedMidwayTest : ChatPaneHarness() {
    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Test
    fun `turned while it still slides in over the list, the chat goes on beside it`() {
        start()
        await(rowOf(ADA_TITLE))
        stopTheClock()
        tap(ADA_TITLE)
        framesUntil("the chat slides in") { shows(composer) }
        type(string(ChatR.string.composer_placeholder), TEXT)
        val left = composerLeft()
        frames(1)
        assertTrue("It has slid in already", composerLeft() < left)

        turn(ON_ITS_SIDE)
        letTheClockRun()

        await(hasText(TEXT))
        await(rowOf(GRACE_TITLE))
    }

    @Test
    fun `turned on its side during a back gesture that is then cancelled, the chat stays each way`() {
        start()
        openAndType()
        holdBackGesture()
        composeRule.waitForIdle()

        turn(ON_ITS_SIDE)
        cancelBackGesture()

        await(hasText(TEXT))
        await(rowOf(GRACE_TITLE))
        turn(UPRIGHT)
        assertTheChatCoversTheList()
        back()
        await(rowOf(GRACE_TITLE))
        awaitNone(hasText(TEXT))
    }

    @Test
    @Config(qualifiers = ON_ITS_SIDE)
    fun `turned upright during a back gesture that is then cancelled, the chat stays each way`() {
        start()
        openAndType()
        holdBackGesture()
        composeRule.waitForIdle()

        turn(UPRIGHT)
        cancelBackGesture()

        assertTheChatCoversTheList()
        turn(ON_ITS_SIDE)
        await(hasText(TEXT))
        await(rowOf(GRACE_TITLE))
    }

    @Test
    fun `turned after Back while the closed chat is still on its way out, it is not in the detail pane`() {
        start()
        open(ADA_TITLE)
        await(messageOf(ChatsScript.ADA))
        stopTheClock()
        back()
        frames(LEAVING_FRAMES)

        turn(ON_ITS_SIDE)
        // The first frame takes the new window.
        frames(1)
        repeat(LEAVING_FRAMES) {
            frames(1)
            assertTrue("Frame $it", shows(nothingOpen))
        }
        letTheClockRun()

        assertTrue(shows(nothingOpen))
        awaitNone(messageOf(ChatsScript.ADA))
        assertEquals(listOf("+${ChatsScript.ADA}", "-${ChatsScript.ADA}"), ChatsScript.openAndClose(tdlib))
    }

    @Test
    fun `opened again while it is still on its way out, and saved then, the chat has nothing of the closed one`() {
        start()
        openAndType()
        stopTheClock()
        back()
        frames(LEAVING_FRAMES)

        openAgainAndRestore()

        await(messageOf(ChatsScript.ADA))
        assertFalse(shows(hasText(TEXT)))
    }

    @Test
    fun `opened again before the closed one is torn down, and saved then, the chat has nothing of that one`() {
        start()
        openAndType()
        stopTheClock()
        back()
        framesUntil("it has left") { !shows(messageOf(ChatsScript.ADA)) }

        openAgainAndRestore()

        await(messageOf(ChatsScript.ADA))
        assertFalse(shows(hasText(TEXT)))
    }

    private fun openAndType() {
        open(ADA_TITLE)
        type(string(ChatR.string.composer_placeholder), TEXT)
        await(hasText(TEXT))
    }

    /** Opens the chat from the list while the one closed is still composed, and has Android destroy the app at once. */
    private fun openAgainAndRestore() {
        // A touch would land on the chat still leaving over the row.
        val opened = opened()
        composeRule.onNode(rowOf(ADA_TITLE)).performSemanticsAction(SemanticsActions.OnClick)
        framesUntil("the chat opens again") { opened() > opened }
        destroyAndComeBack()
        letTheClockRun()
    }

    /** How often a chat was opened in TDLib. */
    private fun opened() = ChatsScript.openAndClose(tdlib).count { it.startsWith("+") }

    private fun composerLeft() =
        composeRule
            .onNode(composer)
            .fetchSemanticsNode()
            .positionInRoot.x

    private fun assertTheChatCoversTheList() {
        await(hasText(TEXT))
        awaitNone(rowOf(GRACE_TITLE))
    }

    /** Runs frames until [condition], which waits for the screens' background dispatchers too. */
    private fun framesUntil(
        what: String,
        condition: () -> Boolean,
    ) {
        repeat(MAX_FRAMES) {
            if (condition()) return
            frames(1)
            Thread.sleep(1)
        }
        error("Not within $MAX_FRAMES frames: $what")
    }

    private val composer = hasSetTextAction()

    private val nothingOpen get() = hasText(string(R.string.chats_no_chat_selected_title))

    private companion object {
        const val TEXT = "About the moth"

        /** Of a way out, far fewer than it takes. */
        const val LEAVING_FRAMES = 3
        const val MAX_FRAMES = 300
    }
}
