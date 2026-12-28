package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.component.scrollingListState
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.SecretChatPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Selecting messages with one finger ([slidesSelection]): held beside a message it selects that one, slid on, those it
 * passes, and at the list's ends the list scrolls along. Held on the message itself it opens the actions, except in
 * selection mode.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SelectionSlideGestureTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatEvent>()
    private val listState: LazyListState = scrollingListState()

    /** What the finger last slid over; selected, as the view model has it. */
    private var passed by mutableStateOf(emptyList<Long>())

    /** How many of them can be selected, as the view model limits it. */
    private var limit = Int.MAX_VALUE
    private var isFull by mutableStateOf(false)

    private val haptics = mutableListOf<HapticFeedbackType>()
    private val haptic =
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                haptics += hapticFeedbackType
            }
        }

    @Test
    fun `holding beside a message selects it, and sliding on and back the ones passed over`() {
        setConversation()

        hold(beside(55))
        assertEquals(listOf(55L), passed)
        slideTo(row(57).center)
        assertEquals(listOf(55L, 56L, 57L), passed)
        slideTo(row(54).center)
        assertEquals(listOf(55L, 54L), passed)
        list().performTouchInput { up() }

        assertEquals(1, events.count { it == SelectionEvent.SlideEnd })
        assertTrue("no menu opened", events.none { it is ChatEvent.ShowMessageActions })
    }

    @Test
    fun `over the row that loads older messages, or a secret chat's intro, the nearest message counts`() {
        val conversation = plainConversation(FEW_MESSAGES)
        val content = conversation.content as ChatContent.Content
        var shown by mutableStateOf(conversation.copy(content = content.copy(isLoadingOlder = true)))
        setConversation { shown }

        hold(beside(3))
        slideTo(Offset(row(1).center.x, row(1).top - INSET))
        assertEquals(listOf(3L, 2L, 1L), passed)
        list().performTouchInput { up() }

        passed = emptyList()
        shown = SecretChatPreviewData.ready.copy(content = content)
        composeRule.waitForIdle()
        hold(beside(3))
        slideTo(Offset(row(1).center.x, row(1).top - INSET))
        assertEquals(listOf(3L, 2L, 1L), passed)
    }

    @Test
    fun `a line for a muted word is passed over, and an album counts as the one entry it is`() {
        val conversation = plainConversation(MESSAGES)
        val content = conversation.content as ChatContent.Content
        val items =
            content.items.map { item ->
                when ((item as ChatItem.Bubble).id) {
                    56L -> item.copy(isMuted = true)
                    54L -> album(id = 54)
                    else -> item
                }
            }
        setConversation { conversation.copy(content = content.copy(items = items.toImmutableList())) }

        hold(beside(55))
        slideTo(row(57).center)
        assertEquals("without the muted one", listOf(55L, 57L), passed)
        slideTo(row(53).center)
        assertEquals("over the album", listOf(55L, 54L, 53L), passed)
    }

    @Test
    fun `swiping from beside a message replies to it`() {
        val events = mutableListOf<ChatEvent>()
        setConversation(onEvent = { if (it is ChatEvent.Reply || it is SelectionEvent) events += it })

        list().performTouchInput {
            down(beside(55).copy(x = width / 2f))
            repeat(SWIPE_STEPS) { moveBy(Offset(width / 3f / SWIPE_STEPS, 0f)) }
            up()
        }
        composeRule.waitForIdle()

        assertEquals(listOf<ChatEvent>(ChatEvent.Reply(55)), events)
    }

    @Test
    fun `holding a message's avatar or its share button opens its actions`() {
        val post =
            ChatPreviewData
                .bubble(55, "Message 55, short", "", sender = UiText.Plain("Ada"), senderId = 2, groupChat = true)
                .copy(hasShareButton = true)
        val conversation = plainConversation(MESSAGES)
        setConversation {
            conversation.copy(
                content = ChatPreviewData.content(post),
                shortcuts = MessageShortcuts(canReply = true, canForward = true),
            )
        }

        val share = composeRule.activity.getString(R.string.message_share)
        composeRule.onNodeWithContentDescription(share, useUnmergedTree = true).performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertEquals(listOf<ChatEvent>(ChatEvent.ShowMessageActions(55)), events)

        val avatar = row(55).let { Offset(it.left + INSET, it.bottom - INSET) }
        list().performTouchInput { longClick(avatar) }
        composeRule.waitForIdle()
        assertEquals(List(2) { ChatEvent.ShowMessageActions(55) }, events)
    }

    @Test
    fun `right to left, the space beside a message is on its other side`() {
        setConversation(LayoutDirection.Rtl)

        hold(beside(55, isRtl = true))
        slideTo(row(54).center)

        assertEquals(listOf(55L, 54L), passed)
    }

    @Test
    fun `holding the message itself opens its actions, and sliding on selects nothing`() {
        setConversation()

        hold(beside(55, isRtl = true))
        slideTo(row(57).center)
        list().performTouchInput { up() }

        assertEquals(listOf(ChatEvent.ShowMessageActions(55)), events)
    }

    @Test
    fun `in selection mode, holding the message itself slides too, and does not toggle it as well`() {
        passed = listOf(1)
        setConversation()

        hold(beside(55, isRtl = true))
        slideTo(row(56).center)
        list().performTouchInput { up() }

        assertEquals(listOf(55L, 56L), passed)
        assertTrue(events.none { it is SelectionEvent.Toggle })
    }

    @Test
    fun `a finger that moves before it is held scrolls the list and selects nothing`() {
        setConversation()

        list().performTouchInput {
            down(beside(55))
            moveBy(Offset(0f, height / 4f))
            advanceEventTime(HOLD_MILLIS)
            up()
        }
        composeRule.waitForIdle()

        assertTrue(listState.canScrollBackward)
        assertEquals(emptyList<ChatEvent>(), events)
    }

    @Test
    fun `at the top of the list, the list scrolls on under the finger and selects what comes`() {
        setConversation()
        hold(beside(55))
        composeRule.mainClock.autoAdvance = false

        slideTo(Offset(list().fetchSemanticsNode().size.width / 2f, 0f))
        composeRule.mainClock.advanceTimeBy(SCROLL_MILLIS)
        val scrolled = passed
        assertTrue("$scrolled", scrolled.size > MESSAGES_ON_SCREEN)
        assertEquals((55L downTo 55L - scrolled.lastIndex).toList(), scrolled)

        // Away from the edge it stays where it is.
        slideTo(list().fetchSemanticsNode().size.let { Offset(it.width / 2f, it.height / 2f) })
        val restedAt = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        composeRule.mainClock.advanceTimeBy(SCROLL_MILLIS)

        assertEquals(restedAt, listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset)
        assertTrue("fewer than at the top", passed.size < scrolled.size)
    }

    @Test
    fun `held under the top bar and slid down, the list stays, until the finger goes back up`() {
        setConversation()
        val top = with(composeRule.density) { listState.layoutInfo.afterContentPadding.toDp() }
        val held = middle(top + NEAR_EDGE)
        val first = (55 downTo 1).first { row(it).run { held.y in this.top..bottom } }
        // Beside it: the user's own messages, the even ones, are at the end.
        hold(held.copy(x = beside(first, isRtl = first % 2 == 0).x))
        assertEquals(listOf(first.toLong()), passed)
        composeRule.mainClock.autoAdvance = false

        slideTo(middle(top + INSIDE_EDGE))
        composeRule.mainClock.advanceTimeBy(SCROLL_MILLIS)
        assertFalse("slid down", listState.canScrollBackward)

        slideTo(middle(top + NEAR_EDGE))
        composeRule.mainClock.advanceTimeBy(SCROLL_MILLIS)
        assertTrue("back up", listState.canScrollBackward)
    }

    @Test
    fun `the list stops where no more messages can be selected, and still scrolls back`() {
        limit = MESSAGES_ON_SCREEN
        setConversation()
        composeRule.mainClock.autoAdvance = false
        hold(beside(55))

        slideTo(middle(0.dp))
        composeRule.mainClock.advanceTimeBy(SCROLL_MILLIS)
        val stoppedAt = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        composeRule.mainClock.advanceTimeBy(SCROLL_MILLIS)

        assertEquals(limit, passed.size)
        assertEquals(stoppedAt, listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset)
        assertTrue("not at the oldest message", listState.canScrollForward)

        slideTo(list().fetchSemanticsNode().size.let { Offset(it.width / 2f, it.height - 1f) })
        composeRule.mainClock.advanceTimeBy(SCROLL_MILLIS)
        assertFalse("back at the newest one", listState.canScrollBackward)
    }

    @Test
    fun `each message the finger slides to ticks, but not those the list scrolls under it`() {
        setConversation()
        hold(beside(55))
        composeRule.mainClock.autoAdvance = false

        slideTo(row(54).center)
        slideTo(row(53).center)
        assertEquals(2, haptics.count { it == HapticFeedbackType.SegmentTick })

        slideTo(middle(0.dp))
        haptics.clear()
        composeRule.mainClock.advanceTimeBy(SCROLL_MILLIS)

        assertTrue(passed.size > MESSAGES_ON_SCREEN)
        assertEquals(emptyList<HapticFeedbackType>(), haptics)
    }

    /** In the middle of the list's width, beside its short messages, [y] down it. */
    private fun middle(y: Dp): Offset =
        with(composeRule.density) { Offset(list().fetchSemanticsNode().size.width / 2f, y.toPx()) }

    private fun album(id: Long): ChatItem.Bubble {
        val media = ContentPreviewData.album(count = 2, minithumbnail = null)
        return ChatPreviewData.bubble(id, "", time = "", album = MessageAlbum(1, persistentListOf(id, id + 1), media))
    }

    private fun setConversation(
        direction: LayoutDirection = LayoutDirection.Ltr,
        onEvent: (ChatEvent) -> Unit = ::onEvent,
        conversation: () -> ChatUiState = { plainConversation(MESSAGES) },
    ) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides direction,
                LocalHapticFeedback provides haptic,
            ) {
                PingogramTheme(dynamicColor = false) {
                    val selection = MessageSelection(passed.toImmutableSet(), persistentListOf(), isFull)
                    ChatScreen(
                        state = conversation().copy(selection = selection.takeIf { passed.isNotEmpty() }),
                        onEvent = onEvent,
                        onBack = {},
                        listState = listState,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        events.clear()
    }

    private fun onEvent(event: ChatEvent) {
        if (event is SelectionEvent || event is ChatEvent.ShowMessageActions) events += event
        if (event is SelectionEvent.Slide) {
            passed = event.messageIds.take(limit)
            isFull = event.messageIds.size > limit
        }
    }

    /** Message [id]'s row, in the list's coordinates. */
    private fun row(id: Int): Rect =
        composeRule
            .onNode(hasContentDescription("Message $id,", substring = true))
            .fetchSemanticsNode()
            .boundsInRoot
            .translate(-list().fetchSemanticsNode().boundsInRoot.topLeft)

    /** The empty space at the end of an incoming message's row; [isRtl], at its left. */
    private fun beside(
        id: Int,
        isRtl: Boolean = false,
    ): Offset = row(id).let { Offset(if (isRtl) it.left + INSET else it.right - INSET, it.center.y) }

    private fun hold(at: Offset) {
        list().performTouchInput { down(at) }
        composeRule.mainClock.advanceTimeBy(HOLD_MILLIS)
        composeRule.waitForIdle()
    }

    private fun slideTo(to: Offset) {
        list().performTouchInput { moveTo(to) }
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun list() = composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG)

    private companion object {
        const val MESSAGES = 60
        const val FEW_MESSAGES = 5
        const val SWIPE_STEPS = 10

        /** More than the compact window has room for. */
        const val MESSAGES_ON_SCREEN = 20

        /** From a row's edge into its bubble, or into the space beside it. */
        const val INSET = 24f

        /** Past the long-press timeout (400 ms). */
        const val HOLD_MILLIS = 1_000L
        const val SCROLL_MILLIS = 5_000L

        /** Below the top bar, both within the edge that scrolls the list (48 dp). */
        val NEAR_EDGE = 6.dp
        val INSIDE_EDGE = 40.dp
    }
}
