package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection.Ltr
import androidx.compose.ui.unit.LayoutDirection.Rtl
import androidx.compose.ui.unit.dp
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.RichBlock
import dev.kyralabs.pingogram.core.domain.model.RichMessage
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection.Off
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection.TowardEnd
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection.TowardStart
import dev.kyralabs.pingogram.core.domain.model.TableCell
import dev.kyralabs.pingogram.core.domain.model.TableCellAlignment
import dev.kyralabs.pingogram.core.testing.FakeSwipeToReplySettingsRepository
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Which way messages are swiped to reply: as Settings → Chats → "Swipe to reply" says (`REQUIREMENTS.md` FR-X33). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SwipeToReplyDirectionTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var direction by mutableStateOf(TowardEnd)
    private var layoutDirection by mutableStateOf(Ltr)
    private var circleColor = Color.Unspecified
    private val replies = mutableListOf<Long>()

    private val message get() = composeRule.onNodeWithContentDescription(MESSAGE)

    private fun setScreen(state: ChatUiState = ChatPreviewData.privateChat) =
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                circleColor = MaterialTheme.colorScheme.surfaceContainerHighest
                CompositionLocalProvider(
                    LocalLayoutDirection provides layoutDirection,
                    LocalSwipeToReplyDirection provides direction,
                ) {
                    ChatScreen(
                        state = state.copy(shortcuts = MessageShortcuts(canReply = true)),
                        onEvent = { if (it is ChatEvent.Reply) replies += it.messageId },
                        onBack = {},
                    )
                }
            }
        }

    /**
     * Moves the finger [by] to the right, or to the left where negative, tells [held] how far the message has followed
     * it, and lets go without speed. Returns how many replies that sent.
     */
    private fun swipe(
        by: Dp,
        held: (moved: Float) -> Unit = {},
    ): Int {
        replies.clear()
        val rest = textLeft()
        message.performTouchInput {
            down(center)
            repeat(STEPS) { moveBy(Offset(by.toPx() / STEPS, 0f)) }
        }
        composeRule.waitForIdle()
        held(textLeft() - rest)
        message.performTouchInput {
            advanceEventTime(HOLD_MILLIS)
            up()
        }
        composeRule.waitForIdle()
        assertEquals("Back in its place", rest, textLeft(), 1f)
        assertTrue("$replies", replies.all { it == MESSAGE_ID })
        return replies.size
    }

    @Test
    fun `a message follows a swipe the chosen way only, and replies once it is far enough`() {
        setScreen()

        // One chat, open all along: it follows each change at once.
        for (layout in listOf(Ltr, Rtl)) {
            for (choice in SwipeToReplyDirection.entries) {
                layoutDirection = layout
                direction = choice
                composeRule.waitForIdle()

                for (by in listOf(ARMED, -ARMED)) {
                    val case = "$choice, $layout, $by"
                    val isRight = by > 0.dp
                    val follows = choice != Off && isRight == ((choice == TowardEnd) == (layout == Ltr))
                    val sent =
                        swipe(by) { moved ->
                            assertEquals("$case, moved $moved", follows, moved * by.value > 0)
                            assertEquals("$case, stays", !follows, moved == 0f)
                            assertEquals("$case, icon at the left", follows && isRight, showsCircle(atLeft = true))
                            assertEquals("$case, icon at the right", follows && !isRight, showsCircle(atLeft = false))
                        }
                    assertEquals("$case, replies", if (follows) 1 else 0, sent)
                    assertEquals("$case, replies to a short swipe", 0, swipe(by / 3))
                }
            }
        }
    }

    private fun textLeft(): Float =
        composeRule
            .onNodeWithText(MESSAGE_TEXT, useUnmergedTree = true)
            .fetchSemanticsNode()
            .positionInWindow.x

    /** Whether the row draws the reply icon's circle, looked at above the icon in it. */
    private fun showsCircle(atLeft: Boolean): Boolean {
        val row = message.captureToImage().toPixelMap()
        val density = composeRule.density.density
        val fromSide = (CIRCLE_CENTER.value * density).toInt()
        val x = if (atLeft) fromSide else row.width - fromSide
        return row[x, (row.height / 2 - ABOVE_ICON.value * density).toInt()] == circleColor
    }

    @Test
    fun `without the swipe, screen readers still reply`() {
        direction = Off
        setScreen()

        val label = RuntimeEnvironment.getApplication().getString(R.string.message_action_reply)
        val reply =
            message.fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
        composeRule.runOnIdle { reply.action() }

        assertEquals(listOf(MESSAGE_ID), replies)
    }

    @Test
    fun `a table that scrolls sideways still does where messages are swiped toward the start`() {
        direction = TowardStart
        setScreen(tableChat())
        val before = lastCellLeft()

        composeRule.onNodeWithText(cell(0), useUnmergedTree = true).performTouchInput {
            down(center)
            repeat(STEPS) { moveBy(Offset(-ARMED.toPx() / STEPS, 0f)) }
            advanceEventTime(HOLD_MILLIS)
            up()
        }
        composeRule.waitForIdle()

        assertTrue("$before to ${lastCellLeft()}", lastCellLeft() < before)
        assertEquals(emptyList<Long>(), replies)
    }

    private fun lastCellLeft(): Float =
        composeRule
            .onNodeWithText(cell(COLUMNS - 1), useUnmergedTree = true)
            .fetchSemanticsNode()
            .positionInWindow.x

    private fun cell(column: Int) = "A wide column $column"

    private fun tableChat(): ChatUiState {
        val cells =
            List(COLUMNS) {
                TableCell(FormattedText(cell(it), persistentListOf()), false, 1, 1, TableCellAlignment.Start)
            }
        val table =
            RichBlock.Table(FormattedText.Empty, persistentListOf(cells.toImmutableList()), true, isStriped = false)
        val content = MessageContent.RichMessage(RichMessage(persistentListOf(table), isRtl = false, isFull = true))
        return ChatPreviewData.privateChat.copy(
            content = ChatPreviewData.content(ChatPreviewData.bubble(MESSAGE_ID, "", "9:46 AM", content = content)),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `the chat follows the setting, and hears nothing more where the default is kept`() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            try {
                val settings = FakeSwipeToReplySettingsRepository()
                SwipeToReplyViewModel(settings).direction.test {
                    assertEquals(TowardEnd, awaitItem())
                    runCurrent()
                    expectNoEvents()

                    settings.setDirection(TowardStart)
                    assertEquals(TowardStart, awaitItem())
                }
            } finally {
                Dispatchers.resetMain()
            }
        }

    private companion object {
        /** Ada's newest message in [ChatPreviewData.privateChat], as screen readers hear it. */
        const val MESSAGE_ID = 11L
        const val MESSAGE_TEXT = "See you there!"
        const val MESSAGE = "Ada, 9:46 AM: $MESSAGE_TEXT"

        /** Past `sizes.swipeReplyDistance`, the touch slop included; a third of it is short of that. */
        val ARMED = 120.dp
        const val STEPS = 12
        const val HOLD_MILLIS = 500L

        /** Where the armed icon's circle is: its center from the row's side, and a place in it above the icon. */
        val CIRCLE_CENTER = 32.dp
        val ABOVE_ICON = 15.dp
        const val COLUMNS = 6
    }
}
