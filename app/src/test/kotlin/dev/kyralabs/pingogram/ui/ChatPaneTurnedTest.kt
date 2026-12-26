package dev.kyralabs.pingogram.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.notifications.NotificationIntents
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.R as ChatR
import dev.kyralabs.pingogram.feature.media.R as MediaR

/**
 * A phone whose window is wide enough for two panes on its side, turned while a chat opened from the chat list is
 * open: the chat moves between over the list and beside it with what its attach menu holds, and leaving it then deletes
 * the files.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
class ChatPaneTurnedTest : ChatPaneHarness() {
    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Test
    fun `two picked photos and their caption stay each way, and the copies go once the user leaves the chat`() {
        start()
        open(ADA_TITLE)
        pickPhotos()
        type(string(ChatR.string.attach_caption), CAPTION)
        val copies = copies()
        assertEquals("Copies: $copies", 2, copies.size)

        listOf(ON_ITS_SIDE, UPRIGHT).forEach { window ->
            turn(window)

            await(photo(1, of = 2))
            await(hasText(CAPTION))
            assertEquals("In $window", copies, copies())
        }

        turn(ON_ITS_SIDE)
        leaveTheChat()
        awaitNoCopies()
    }

    @Test
    fun `a half filled poll form stays each way, also in a topic opened in the pane`() {
        // Private chats have no polls.
        ForumScript(tdlib)
        start()
        open(ForumScript.TITLE)
        click(rowOf(ForumScript.TOPIC_NAME))
        click(hasContentDescription(string(ChatR.string.attach)))
        click(hasContentDescription(string(ChatR.string.attach_poll)))
        type(string(ChatR.string.poll_question), QUESTION)
        type(string(ChatR.string.poll_option, 1), OPTION)

        listOf(ON_ITS_SIDE, UPRIGHT).forEach { window ->
            turn(window)

            await(hasText(QUESTION))
            await(hasText(OPTION))
        }
    }

    @Test
    fun `a photo taken by the camera while the phone turned is there`() {
        start()
        open(ADA_TITLE)
        openTheCamera()
        activity.pause().stop()
        turn(ON_ITS_SIDE)
        activity.restart().start()
        composeRule.waitForIdle()

        takePhoto()
        activity.resume()

        await(photo(1, of = 1))
        leaveTheChat()
        awaitNoCopies()
    }

    @Test
    @Config(qualifiers = ON_ITS_SIDE)
    fun `it is there too where the camera answers before the first frame, and turned back`() {
        start()
        open(ADA_TITLE)
        openTheCamera()
        activity.pause().stop()
        turn(UPRIGHT, waits = false)
        activity.restart().start()
        takePhoto()
        activity.resume()

        await(photo(1, of = 1))
        leaveTheChat()
        awaitNoCopies()
    }

    @Test
    fun `a topic opened in the pane stays open with its photos each way`() {
        ForumScript(tdlib)
        start()
        open(ForumScript.TITLE)
        click(rowOf(ForumScript.TOPIC_NAME))
        pickPhotos()
        val copies = copies()

        listOf(ON_ITS_SIDE, UPRIGHT).forEach { window ->
            turn(window)

            await(photo(1, of = 2))
            assertEquals("In $window", copies, copies())
        }

        // The preview, then the topic, back to the group's topics.
        repeat(2) { back() }
        await(rowOf(ForumScript.TOPIC_NAME))
        awaitNoCopies()
    }

    @Test
    fun `another chat opened after the phone turned never gets the photos`() {
        start()
        open(ADA_TITLE)
        pickPhotos()
        turn(ON_ITS_SIDE)
        await(photo(1, of = 2))

        val notification =
            checkNotNull(NotificationIntents.openChat(RuntimeEnvironment.getApplication(), ChatsScript.GRACE))
        composeRule.runOnUiThread { activity.newIntent(notification) }

        await(hasContentDescription(ChatsScript.olderMessage.getValue(ChatsScript.GRACE), substring = true))
        awaitNoCopies()
        composeRule.onNode(photo(1, of = 2)).assertDoesNotExist()
    }

    @Test
    fun `turned on its side with the photo editor open, the edit reaches its photo and no copy is deleted`() =
        editReachesItsPhoto(turnedTo = ON_ITS_SIDE)

    @Test
    @Config(qualifiers = ON_ITS_SIDE)
    fun `turned upright with the photo editor open, the edit reaches its photo and no copy is deleted`() =
        editReachesItsPhoto(turnedTo = UPRIGHT)

    @Test
    fun `turned on its side and back, the messages still scroll and the list knows where it is`() {
        tdlib.on(TdApi.GetChatHistory::class) {
            val page = with(ChatsScript) { notes.page(it.fromMessageId, it.offset, it.limit) }
            TdResult.Success(TdApiFixtures.messages(*page.toTypedArray()))
        }
        start()
        open(ADA_TITLE)
        await(hasContentDescription(NOTE, substring = true))

        listOf(ON_ITS_SIDE, UPRIGHT).forEach { window ->
            turn(window)
            await(messageList)
            val (position, first) = firstShown()

            composeRule.onNode(messageList).performTouchInput { swipeDown() }
            composeRule.waitForIdle()

            val (newPosition, newFirst) = firstShown()
            assertNotEquals("In $window, the list's own position", position, newPosition)
            assertNotEquals("In $window, the first message on screen", first, newFirst)
        }
    }

    @Test
    fun `at any width, a message taller than the screen stays at the same lines`() {
        val tall =
            TdApiFixtures.message(
                id = notes.first().id + 1,
                chatId = ChatsScript.ADA,
                content = TdApiFixtures.messageText((1..WORDS).joinToString(" ") { "$NOTE$it" }),
            )
        tdlib.on(TdApi.GetChatHistory::class) {
            val page = with(ChatsScript) { (listOf(tall) + notes).page(it.fromMessageId, it.offset, it.limit) }
            TdResult.Success(TdApiFixtures.messages(*page.toTypedArray()))
        }
        start()
        open(ADA_TITLE)
        await(hasContentDescription("${NOTE}1 ", substring = true))
        composeRule.onNode(messageList).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, SCROLLED_UP) }
        composeRule.waitForIdle()
        val before = partBelow()
        assertTrue("Below the bottom: $before", before in 0.1f..0.9f)

        // One pane, two that leave the conversation about as wide as upright, two with a wide one.
        listOf(SMALLER_ON_ITS_SIDE, ON_ITS_SIDE, TABLET, UPRIGHT).forEach { window ->
            turn(window)

            await(messageList)
            assertEquals("In $window", before, partBelow(), 0.01f)
        }
    }

    /** The part of the newest message, taller than the screen, that is below the bottom. */
    private fun partBelow(): Float {
        val list = composeRule.onNode(messageList).fetchSemanticsNode()
        val message = composeRule.onNode(hasContentDescription("${NOTE}1 ", substring = true)).fetchSemanticsNode()
        // Of the first entry, the list says how many pixels it is scrolled by.
        return list.config[SemanticsProperties.VerticalScrollAxisRange].value() / message.size.height
    }

    /** Edits the second of two photos, the phone [turnedTo] the other way meanwhile. */
    private fun editReachesItsPhoto(turnedTo: String) {
        start()
        open(ADA_TITLE)
        pickPhotos()
        val copies = copies()
        click(photo(2, of = 2))
        await(hasContentDescription(string(MediaR.string.photo_editor_rotate)))
        awaitNone(photo(1, of = 2))

        turn(turnedTo)
        assertEquals(copies, copies())
        click(hasContentDescription(string(MediaR.string.photo_editor_rotate)))
        click(hasText(string(MediaR.string.photo_editor_done)) and isEnabled())

        await(edited(2, of = 2))
        assertFalse(shows(edited(1, of = 2)))
        assertTrue("Copies: ${copies()}, before: $copies", copies().containsAll(copies))
        leaveTheChat()
        awaitNoCopies()
    }

    private fun edited(
        number: Int,
        of: Int,
    ) = hasContentDescription(string(ChatR.string.attach_item_edited, "Photo $number of $of"))

    /** Where the message list says it is, and the note at its top. */
    private fun firstShown(): Pair<Float, String> {
        val list = composeRule.onNode(messageList).fetchSemanticsNode()
        val top =
            composeRule
                .onAllNodes(hasContentDescription(NOTE, substring = true))
                .fetchSemanticsNodes()
                .filter { it.boundsInRoot.bottom > list.boundsInRoot.top }
                .minBy { it.boundsInRoot.top }
        val range = list.config[SemanticsProperties.VerticalScrollAxisRange]
        return range.value() to top.config[SemanticsProperties.ContentDescription].joinToString()
    }

    private val messageList =
        SemanticsMatcher("the message list") {
            it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null
        } and hasAnyDescendant(hasContentDescription(NOTE, substring = true))

    /** A history longer than either window, newest first. */
    private val notes =
        List(NOTES) { index ->
            TdApiFixtures.message(
                id = ChatsScript.olderMessageOf(ChatsScript.ADA).id + NOTES - index,
                chatId = ChatsScript.ADA,
                content = TdApiFixtures.messageText("$NOTE ${NOTES - index}"),
            )
        }

    private companion object {
        const val CAPTION = "Both from the moth"
        const val QUESTION = "Which relay?"
        const val OPTION = "Relay 70"
        const val NOTE = "Note"
        const val NOTES = 60
        const val WORDS = 900
        const val SCROLLED_UP = 2_000f

        /** A phone on its side that is not wide enough for two panes. */
        const val SMALLER_ON_ITS_SIDE = "w800dp-h384dp-land-xxhdpi"
        const val TABLET = "w1280dp-h800dp-land-xxhdpi"
    }
}
