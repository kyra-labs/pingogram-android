package dev.kyralabs.pingogram.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.core.domain.repository.SwipeToReplySettingsRepository
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.ui.ChatsScript.ADA
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import javax.inject.Inject
import dev.kyralabs.pingogram.feature.chat.R as ChatR

/**
 * Settings → Chats → "Swipe to reply" (`REQUIREMENTS.md` FR-X33) in the app itself, the chat open beside the chat
 * list: it follows the setting from the next swipe on, and a message swiped toward the list stays in its own pane.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@Config(qualifiers = ON_ITS_SIDE)
class SwipeToReplySettingTest : ChatPaneHarness() {
    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Inject
    lateinit var settings: SwipeToReplySettingsRepository

    private val message = messageOf(ADA)

    init {
        val properties = TdApi.MessageProperties().apply { canBeReplied = true }
        tdlib.on(TdApi.GetMessageProperties::class, TdResult.Success(properties))
    }

    @Test
    fun `swiped toward the chat list, a message replies as soon as the setting says so, and stays off the list`() {
        start()
        open(ADA_TITLE)
        await(message)
        runBlocking { settings.setDirection(SwipeToReplyDirection.TowardStart) }
        composeRule.waitForIdle()
        val paneLeft =
            composeRule
                .onNode(hasTestTag(MESSAGES))
                .fetchSemanticsNode()
                .positionInWindow.x
                .toInt()
        val before = window()

        composeRule.onNode(message).performTouchInput {
            down(center)
            repeat(STEPS) { moveBy(Offset(-SWIPE.toPx() / STEPS, 0f)) }
        }
        composeRule.waitForIdle()

        val text = composeRule.onNodeWithText(ChatsScript.olderMessage.getValue(ADA), useUnmergedTree = true)
        val textLeft = text.fetchSemanticsNode().positionInWindow.x
        assertTrue("The message at $textLeft goes past the pane's edge at $paneLeft", textLeft < paneLeft)
        val changed = changedColumns(before, window())
        assertTrue("The message moved", changed.any { it >= paneLeft })
        assertEquals("Drawn beside the pane", emptyList<Int>(), changed.filter { it < paneLeft })

        composeRule.onNode(message).performTouchInput { up() }
        await(hasContentDescription(string(ChatR.string.composer_reply_cancel)))
    }

    private fun window(): IntArray = composeRule.onNode(isRoot()).pixels()

    /** The columns of the window that [before] and [after] draw differently. */
    private fun changedColumns(
        before: IntArray,
        after: IntArray,
    ): List<Int> {
        val width =
            composeRule
                .onNode(isRoot())
                .fetchSemanticsNode()
                .size.width
        return before.indices
            .filter { before[it] != after[it] }
            .map { it % width }
            .distinct()
            .sorted()
    }

    private companion object {
        /** The conversation's messages (`MESSAGE_LIST_TEST_TAG`), as wide as its pane. */
        const val MESSAGES = "message_list"

        /** Past `sizes.swipeReplyDistance`, the touch slop included. */
        val SWIPE = 160.dp
        const val STEPS = 16
    }
}
