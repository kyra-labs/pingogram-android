package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.domain.model.DoubleTapAction
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.ui.component.rememberScrollingListState
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ShareButtonPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Taps in the empty space beside a message ([bubbleTaps], `REQUIREMENTS.md` FR-C6), left to right and right to left:
 * up to a touch target's width from its bubble they count as on it, whatever the bubble holds; farther away, on what
 * else the row holds and in every other gesture nothing changes. One dp is a pixel here.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class BesideTapsTest(
    private val direction: LayoutDirection,
) {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatEvent>()
    private var state by mutableStateOf(ChatPreviewData.privateChat)
    private lateinit var listState: LazyListState

    private fun setScreen(
        initial: ChatUiState,
        double: DoubleTapAction = DoubleTapAction.Reply,
    ) {
        state = initial
        val doubleTap = DoubleTapReaction(reaction = null, incoming = double, outgoing = double)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides direction,
                LocalDoubleTapReaction provides doubleTap,
            ) {
                PingogramTheme(dynamicColor = false) {
                    listState = rememberScrollingListState()
                    ChatScreen(state = state, onEvent = { events += it }, onBack = {}, listState = listState)
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        events.clear()
    }

    /** What the user would notice. */
    private val seen get() = events.filter { it.isSeen }

    private val ChatEvent.isSeen: Boolean
        get() =
            this is ChatEvent.ShowMessageActions || this is ChatEvent.Reply || this is ChatEvent.OpenProfile ||
                this is ChatEvent.OpenMedia || this is ChatEvent.Forward || this is SelectionEvent

    /** On the page itself: a selection's handles are windows of their own. */
    private fun touch(gesture: TouchInjectionScope.() -> Unit) =
        composeRule.onAllNodes(isRoot()).onFirst().performTouchInput(gesture)

    private fun settle() = composeRule.mainClock.advanceTimeBy(SETTLE_MILLIS)

    private fun textOf(message: String): Rect =
        composeRule
            .onNodeWithText(message, substring = true, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot

    /** [distance] beside the text of the user's own [message], on the side where its row is empty. */
    private fun besideOwn(
        distance: Float,
        message: String = OWN,
    ): Offset =
        textOf(message).run {
            Offset(if (direction == LayoutDirection.Ltr) left - distance else right + distance, center.y)
        }

    /**
     * What a tap does across the row of message [name], [fromBottom] above its bottom, from the row's start to its end
     * in steps of [STEP]: each kind of event, or null for nothing, with how many taps in a row did it.
     */
    private fun across(
        name: String,
        fromBottom: Float,
    ): List<Pair<Any?, Int>> {
        val row =
            composeRule.onNode(hasContentDescription(name, substring = true)).fetchSemanticsNode().boundsInRoot
        val runs = mutableListOf<Pair<Any?, Int>>()
        var x = STEP / 2f
        while (x < row.width) {
            events.clear()
            val at = if (direction == LayoutDirection.Ltr) row.left + x else row.right - x
            touch { click(Offset(at, row.bottom - fromBottom)) }
            settle()
            val done = seen.singleOrNull()?.let { it::class }
            if (runs.lastOrNull()?.first == done && runs.isNotEmpty()) {
                runs[runs.lastIndex] = done to runs.last().second + 1
            } else {
                runs += done to 1
            }
            x += STEP
        }
        return runs
    }

    @Test
    fun `a tap beside a message opens its menu, one farther away nothing`() {
        setScreen(ChatPreviewData.privateChat)

        touch { click(besideOwn(FAR)) }
        settle()
        assertEquals(emptyList<ChatEvent>(), seen)
        touch { click(besideOwn(NEAR)) }
        settle()

        assertEquals(listOf<ChatEvent>(ChatEvent.ShowMessageActions(OWN_ID)), seen)
    }

    @Test
    fun `where a double tap does nothing, a tap beside a message opens its menu at once`() {
        setScreen(ChatPreviewData.privateChat, double = DoubleTapAction.Nothing)

        touch { click(besideOwn(NEAR)) }
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals(listOf<ChatEvent>(ChatEvent.ShowMessageActions(OWN_ID)), seen)
    }

    @Test
    fun `two quick taps do what a double tap does, beside the message or half on it, and nothing farther away`() {
        setScreen(ChatPreviewData.privateChat)
        val (beside, far) = besideOwn(NEAR) to besideOwn(FAR)
        val on = textOf(OWN).center

        for ((first, second) in listOf(beside to beside, on to beside, beside to on)) {
            events.clear()
            touch {
                click(first)
                advanceEventTime(BETWEEN_TAPS_MILLIS)
                click(second)
            }
            settle()
            assertEquals(listOf<ChatEvent>(ChatEvent.Reply(OWN_ID)), seen)
        }
        events.clear()
        touch { doubleClick(far) }
        settle()
        assertEquals(emptyList<ChatEvent>(), seen)
    }

    @Test
    fun `beside a photo the menu opens, not the viewer, exactly a touch target's width from it`() {
        val photo =
            MessageContent.Photo(
                photo = Photo(sizes = persistentListOf(), minithumbnail = null),
                caption = FormattedText.Empty,
                hasSpoiler = false,
                isSecret = false,
                showCaptionAboveMedia = false,
            )
        val message = ChatPreviewData.bubble(1, "", "9:41 AM", isOutgoing = true, content = photo)
        setScreen(ChatPreviewData.privateChat.copy(content = ChatPreviewData.content(message)))

        val runs = across("9:41 AM", fromBottom = PHOTO_MIDDLE)

        val (far, beside, on) = runs
        assertEquals(null, far.first)
        assertEquals(ChatEvent.ShowMessageActions::class, beside.first)
        assertEquals(TARGET / STEP, beside.second.toFloat(), 1f)
        assertEquals(ChatEvent.OpenMedia::class, on.first)
    }

    @Test
    fun `the sender's avatar keeps its taps`() {
        val chat = ChatPreviewData.groupChat
        val loaded = chat.content as ChatContent.Content
        val items = loaded.items.map { if (it is ChatItem.Bubble) it.copy(senderUserId = it.senderId) else it }
        setScreen(chat.copy(content = ChatPreviewData.content(*items.toTypedArray())))
        val group = across(GROUP_MESSAGE, fromBottom = LOW).map { it.first }
        assertEquals(ChatEvent.OpenProfile::class, group.first())
        // The reactions at the bubble's end keep their taps as well.
        assertEquals(setOf(ChatEvent.ShowMessageActions::class), group.drop(1).filterNotNull().toSet())
    }

    @Test
    fun `a tap on an avatar that opens no profile does nothing`() {
        setScreen(ChatPreviewData.groupChat)

        val done = across(GROUP_MESSAGE, fromBottom = AVATAR_MIDDLE)

        assertEquals(null to AVATAR_STEPS, done.first())
        assertEquals(ChatEvent.ShowMessageActions::class, done[1].first)
    }

    @Test
    fun `the share button keeps its taps`() {
        setScreen(ShareButtonPreviewData.channel)

        val done = across(CHANNEL_POST, fromBottom = LOW).mapNotNull { it.first }

        assertEquals(setOf(ChatEvent.ShowMessageActions::class, ChatEvent.Forward::class), done.toSet())
    }

    @Test
    fun `in selection mode a tap beside a message only selects it`() {
        val selection = MessageSelection(persistentSetOf(1L), persistentListOf())
        setScreen(ChatPreviewData.privateChat.copy(selection = selection))

        touch { click(besideOwn(NEAR)) }
        settle()

        assertEquals(listOf<ChatEvent>(SelectionEvent.Toggle(OWN_ID)), seen)
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `a mouse's click or double click beside a message does nothing`() {
        setScreen(ChatPreviewData.privateChat)
        val at = besideOwn(NEAR)

        composeRule.onRoot().performMouseInput { click(at) }
        settle()
        composeRule.onRoot().performMouseInput { doubleClick(at) }
        settle()

        assertEquals(emptyList<ChatEvent>(), seen)
    }

    @Test
    fun `a tap beside a message that ends a selection of text does only that`() {
        val copying = ChatPreviewData.privateChat.copy(shortcuts = MessageShortcuts(canReply = true, canCopy = true))
        setScreen(copying)
        touch { longClick(textOf(OWN).center) }
        settle()
        assertEquals(emptyList<ChatEvent>(), seen)

        touch { click(besideOwn(NEAR)) }
        settle()
        assertEquals(emptyList<ChatEvent>(), seen)
        touch { click(besideOwn(NEAR)) }
        settle()

        assertEquals(listOf<ChatEvent>(ChatEvent.ShowMessageActions(OWN_ID)), seen)
    }

    @Test
    fun `a tap beside a message that stops the list's fling does only that`() {
        setScreen(plainConversation(MANY))
        val list = composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG)
        list.performTouchInput { swipeDown(startY = top + height / 4f, endY = bottom, durationMillis = FLING_MILLIS) }
        repeat(FLING_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        assertTrue("the list should still fling", listState.isScrollInProgress)

        // The user's own messages are the even ones.
        val shown = MANY - listState.firstVisibleItemIndex - IN_VIEW
        val at = besideOwn(NEAR, message = "Message ${shown - shown % 2},")
        touch { click(at) }
        settle()
        assertEquals(emptyList<ChatEvent>(), seen)
        touch { click(at) }
        settle()

        assertEquals(1, seen.count { it is ChatEvent.ShowMessageActions })
    }

    @Test
    fun `holding beside a message still selects it`() {
        setScreen(ChatPreviewData.privateChat)

        touch { longClick(besideOwn(NEAR)) }
        settle()

        assertEquals(SelectionEvent.Slide(listOf(OWN_ID)), seen.first())
        assertTrue(seen.none { it is ChatEvent.ShowMessageActions })
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun directions() = LayoutDirection.entries

        private const val OWN = "Delivered, not read yet"
        private const val OWN_ID = 7L
        private const val GROUP_MESSAGE = "Has anyone tried"
        private const val CHANNEL_POST = "New icons are out."

        /** From a bubble's text: within a touch target's width of the bubble, and beyond it. */
        private const val NEAR = 40f
        private const val FAR = 90f

        private const val TARGET = 48f
        private const val STEP = 8f

        /** Across an avatar's 32 dp. */
        private const val AVATAR_STEPS = 4

        /** Above a row's bottom: into the middle of a photo, and level with the avatar and the share button. */
        private const val PHOTO_MIDDLE = 80f
        private const val LOW = 20f

        /** Above the row's bottom, whose bubble has reactions below it: into the middle of the avatar. */
        private const val AVATAR_MIDDLE = 45f

        private const val BETWEEN_TAPS_MILLIS = 100L
        private const val SETTLE_MILLIS = 1_000L
        private const val MANY = 60
        private const val IN_VIEW = 5
        private const val FLING_MILLIS = 100L
        private const val FLING_FRAMES = 3
    }
}
