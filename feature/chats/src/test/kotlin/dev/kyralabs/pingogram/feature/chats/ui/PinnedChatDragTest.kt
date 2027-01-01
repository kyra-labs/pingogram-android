package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Holding a pinned chat and moving it (`REQUIREMENTS.md` FR-L8a), on a screen whose host changes its rows as the view
 * model would: the new order shows at once, or is refused.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PinnedChatDragTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val haptics = RecordingHaptics()
    private val listState = LazyListState()
    private val events = mutableListOf<ChatListEvent>()
    private var refuses = false
    private var state by mutableStateOf(pinned(PINNED))
    private var swipes by mutableStateOf(ChatSwipes())
    private var fontScale by mutableStateOf(1f)
    private var direction by mutableStateOf(LayoutDirection.Ltr)

    @Test
    fun `held and let go, a pinned chat is selected as the finger lifts`() {
        setScreen()

        row(ADA).performTouchInput { hold() }
        assertEquals(emptyList<ChatListEvent>(), events)
        row(ADA).performTouchInput { up() }

        assertEquals(listOf<ChatListEvent>(ChatListEvent.ChatLongClicked(ADA)), events)
        assertEquals(1, haptics.played.count { it == HapticFeedbackType.LongPress })
    }

    @Test
    fun `held and moved, it changes places, and is not selected`() {
        setScreen()

        carry(ADA, rows = 1f)

        assertEquals(listOf<ChatListEvent>(ChatListEvent.ReorderPinned(persistentListOf(1, 3, ADA, 4))), events)
        assertEquals(listOf<Long>(1, 3, ADA, 4, 5), shownRows().take(5))
        assertEquals(1, haptics.played.count { it == AppHapticEffect.Landing })
    }

    @Test
    fun `thrown up, the last one lands at the top, and the list stays where it is`() {
        setScreen()

        row(4).performTouchInput {
            hold()
            repeat(6) { moveBy(Offset(0f, -height / 6f), delayMillis = 8) }
            up()
        }
        composeRule.waitForIdle()

        assertEquals(listOf<ChatListEvent>(ChatListEvent.ReorderPinned(persistentListOf(4, 1, ADA, 3))), events)
        assertEquals(0 to 0, listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset)
    }

    @Test
    fun `while it is held neither the row nor the folders swipe`() {
        setScreen()
        listOf(ChatSwipes(), ChatSwipes(changesFolder = true)).forEach {
            swipes = it
            composeRule.waitForIdle()

            carry(ADA, widths = -0.5f)

            assertEquals(emptyList<ChatListEvent>(), events)
        }
    }

    @Test
    fun `chats that aren't pinned, one alone, and those in selection mode are as before`() {
        setScreen()
        row(6).performTouchInput { hold() }
        assertEquals(listOf<ChatListEvent>(ChatListEvent.ChatLongClicked(6)), events)
        row(6).performTouchInput { up() }

        state = state.copy(selection = ChatSelection(persistentSetOf(6L), persistentListOf()))
        composeRule.waitForIdle()
        row(ADA).performTouchInput { hold() }
        assertEquals(ChatListEvent.ChatLongClicked(ADA), events.last())
        row(ADA).performTouchInput { up() }

        state = pinned(1)
        composeRule.waitForIdle()
        row(1).performTouchInput { hold() }
        assertEquals(ChatListEvent.ChatLongClicked(1), events.last())
        row(1).performTouchInput { up() }
    }

    @Test
    fun `a second finger that holds another pinned chat leaves the first one in the hand`() {
        setScreen()
        val (ada, fourth) = listOf(ADA, 4L).map { row(it).fetchSemanticsNode().boundsInRoot }

        composeRule.onRoot().performTouchInput {
            down(0, ada.center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 1)
            move()
            down(1, fourth.center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 1)
            move()
            repeat(STEPS) {
                updatePointerBy(0, Offset(0f, ada.height / STEPS))
                move(STEP_MILLIS)
            }
            advanceEventTime(STOP_MILLIS)
            up(0)
            up(1)
        }
        composeRule.waitForIdle()

        assertEquals(listOf<ChatListEvent>(ChatListEvent.ReorderPinned(persistentListOf(1, 3, ADA, 4))), events)
    }

    @Test
    fun `a chat unpinned while it is held looks as before`() {
        setScreen()
        state = pinned(1)
        val unpinned = colorOf(ADA)
        state = pinned(PINNED)
        row(ADA).performTouchInput { hold() }
        assertNotEquals(unpinned, colorOf(ADA))

        state = pinned(1)

        assertEquals(unpinned, colorOf(ADA))
    }

    @Test
    fun `a refused order is taken back`() {
        refuses = true
        setScreen()

        carry(ADA, rows = 1f)

        assertEquals(1, events.size)
        assertEquals(listOf<Long>(1, ADA, 3, 4), shownRows().take(4))
    }

    @Test
    fun `without a finger a long press selects at once`() {
        setScreen()

        row(ADA).performSemanticsAction(SemanticsActions.OnLongClick)

        assertEquals(listOf<ChatListEvent>(ChatListEvent.ChatLongClicked(ADA)), events)
    }

    @Test
    fun `moved and brought back, nothing happens`() {
        setScreen()

        row(ADA).performTouchInput {
            hold()
            drag(Offset(0f, height.toFloat()))
            drag(Offset(0f, -height.toFloat()))
            advanceEventTime(STOP_MILLIS)
            up()
        }
        composeRule.waitForIdle()

        assertEquals(emptyList<ChatListEvent>(), events)
    }

    @Test
    fun `the first one moved down leaves the list where it is, scrolled to it or not`() {
        setScreen()
        listOf(0, 1).forEach { index ->
            state = pinned(PINNED)
            composeRule.runOnIdle { listState.requestScrollToItem(index) }
            composeRule.waitForIdle()

            carry(1, rows = 1f)

            assertEquals(listOf<Long>(ADA, 1, 3, 4), shownRows().take(4))
            assertEquals(index to 0, listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset)
        }
    }

    @Test
    fun `it moves in compact rows, at the largest font, right to left, and above communities`() {
        val communities = (ChatListPreviewData.withCommunities.content as ChatListContent.Content).communities
        setScreen()
        val looks =
            listOf(
                { swipes = ChatSwipes(compact = true) },
                { fontScale = 2f },
                { direction = LayoutDirection.Rtl },
                { state = state.copy(content = state.chats.copy(communities = communities.below(PINNED))) },
            )
        looks.forEach { look ->
            events.clear()
            state = pinned(PINNED)
            look()
            composeRule.waitForIdle()

            carry(1, rows = PINNED.toFloat())

            val order = persistentListOf<Long>(ADA, 3, 4, 1)
            assertEquals(listOf<ChatListEvent>(ChatListEvent.ReorderPinned(order)), events)
            assertEquals(order, shownRows().take(order.size))
        }
    }

    /** The chat list; a new order of the pinned chats shows, unless the list [refuses] it. */
    private fun setScreen() =
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    *haptics.provided(),
                    LocalChatSwipes provides swipes,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                    LocalLayoutDirection provides direction,
                ) {
                    ChatListScreen(
                        state = state,
                        onEvent = { event ->
                            if (event.isByUser()) events += event
                            if (event is ChatListEvent.ReorderPinned) state = state.reordered(event.chatIds)
                        },
                        listState = listState,
                    )
                }
            }
        }

    /** What the list reports by itself as it shows and scrolls is not what the user does. */
    private fun ChatListEvent.isByUser() = this !is ChatListEvent.NearEndChanged && this !is ChatListEvent.RowsShown

    private fun ChatListUiState.reordered(order: List<Long>): ChatListUiState {
        if (refuses) return copy(refusedPinnedOrders = refusedPinnedOrders + 1)
        val pinned = order.map { id -> chats.items.first { it.id == id } }
        return copy(content = chats.copy(items = (pinned + chats.items.drop(pinned.size)).toImmutableList()))
    }

    private val ChatListUiState.chats get() = content as ChatListContent.Content

    /** These entries right below the [count] pinned chats. */
    private fun List<CommunityEntry>.below(count: Int) = map { it.copy(before = count) }.toImmutableList()

    private fun row(chatId: Long): SemanticsNodeInteraction =
        composeRule.onNode(hasContentDescription("Chat $chatId,", substring = true) and hasClickAction())

    /** The color of the row of [chatId] between its edge and its picture. */
    private fun colorOf(chatId: Long): Color {
        composeRule.waitForIdle()
        return row(chatId).captureToImage().toPixelMap().run { get(EDGE, height / 2) }
    }

    /** The chats of the rows on screen, in their order. */
    private fun shownRows(): List<Long> = listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long }

    /** Holds the row of [chatId], moves it by so many [rows] and [widths] of it, and lets it go, as it stands still. */
    private fun carry(
        chatId: Long,
        rows: Float = 0f,
        widths: Float = 0f,
    ) {
        row(chatId).performTouchInput {
            hold()
            drag(Offset(widths * width, rows * height))
            advanceEventTime(STOP_MILLIS)
            up()
        }
        composeRule.waitForIdle()
    }

    private fun TouchInjectionScope.hold() {
        down(center)
        advanceEventTime(viewConfiguration.longPressTimeoutMillis + 1)
        move()
    }

    /** Moves the finger in small steps, as it comes from a screen. */
    private fun TouchInjectionScope.drag(way: Offset) =
        repeat(STEPS) { moveBy(way / STEPS.toFloat(), delayMillis = STEP_MILLIS) }

    private companion object {
        const val PINNED = 4
        const val ADA = 2L
        const val STEPS = 10
        const val STEP_MILLIS = 32L

        /** In the row, before its picture. */
        const val EDGE = 6

        /** Long enough that the finger has no speed left. */
        const val STOP_MILLIS = 200L

        /** The preview's rows, named by their ids, the first [count] of them pinned. */
        fun pinned(count: Int): ChatListUiState {
            val items =
                ChatListPreviewData.items
                    .map { it.copy(title = UiText.Plain("Chat ${it.id}"), isPinned = it.id <= count) }
                    .toImmutableList()
            return ChatListPreviewData.contentWithFolders.copy(
                content = ChatListContent.Content(items, pinnedCount = count),
                selectedFolderId = 1,
            )
        }
    }
}
