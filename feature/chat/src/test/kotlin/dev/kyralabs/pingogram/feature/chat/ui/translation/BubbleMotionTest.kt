package dev.kyralabs.pingogram.feature.chat.ui.translation

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatContent
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ChatScreen
import dev.kyralabs.pingogram.feature.chat.ui.ChatUiState
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.GroupPosition
import dev.kyralabs.pingogram.feature.chat.ui.MESSAGE_LIST_TEST_TAG
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * The conversation while a message on screen changes to its translation or summary and back (`docs/DESIGN_SYSTEM.md` §6
 * "Message translation"), frame by frame: the size moves without a jump, nothing overlaps, and the place is kept.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class BubbleMotionTest {
    private val motion =
        object : MotionDurationScale {
            override var scaleFactor = 1f
        }

    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = motion)

    private lateinit var listState: LazyListState

    private val chat = longChat()
    private var state by mutableStateOf(chat)

    @Test
    fun `the size moves from the old one to the new one, a little in each frame`() {
        setScreen(at = MIDDLE)
        val message = middleMessage()
        val start = entry(message).size

        val heights = framesOf(message, LONG) { entry(message).size }

        val end = entry(message).size
        assertTrue("the translation is not taller", end > start)
        assertEquals("it jumped at the start", start, heights.first())
        assertTrue("no frame on the way", heights.count { it in start + 1 until end } > MIN_FRAMES)
        val steps = heights.zipWithNext { a, b -> abs(b - a) }
        assertTrue("it jumped by ${steps.max()} of ${end - start} px", steps.max() < (end - start) / 2)
    }

    @Test
    fun `no message overlaps another in any frame, at the newest message or away from it`() {
        for (at in listOf(0, MIDDLE)) {
            setScreen(at)
            val message = middleMessage()
            for (text in listOf(LONG, SHORT, null)) framesOf(message, text) { assertNoOverlap("$text, from $at") }
        }
    }

    @Test
    fun `away from the newest message everything above the text stays in place in every frame`() {
        setScreen(at = MIDDLE)
        val message = middleMessage()
        val older = listState.layoutInfo.visibleItemsInfo.filter { it.key is Long && (it.key as Long) < message }
        assertTrue(older.isNotEmpty())
        val top = entry(message).run { offset + size }

        for (text in listOf(LONG, SHORT, null)) {
            framesOf(message, text) {
                assertEquals("the top of the message moved", top, entry(message).run { offset + size })
                older.forEach { assertEquals("message ${it.key} moved", it.offset, entry(it.key).offset) }
            }
        }
    }

    @Test
    fun `the whole chat translated from its bar keeps the place, and no message overlaps another`() {
        setScreen(at = MIDDLE)
        val first =
            listState.layoutInfo.visibleItemsInfo
                .last { it.offset < viewport() }
                .key
        val top = entry(first).run { offset + size }
        assertTrue("it does not begin above the screen", top > viewport())
        val all = (1..MESSAGES).toList()

        framesOf(state.showing(all, LONG)) {
            assertEquals("the message at the top moved", top, entry(first).run { offset + size })
            assertNoOverlap("all of them to $LONG")
        }
        framesOf(state.showing(all, null)) {
            // It began above the screen, and gets shorter: it comes down until all of it shows, and no further.
            assertTrue("the message at the top moved", entry(first).run { offset + size } in viewport()..top)
            assertNoOverlap("all of them back")
        }
    }

    @Test
    fun `under a finger everything above the text stays where the finger holds it`() {
        setScreen(at = MIDDLE)
        composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG).performTouchInput {
            down(center)
            repeat(DRAG_STEPS) { moveBy(Offset(0f, viewConfiguration.touchSlop)) }
        }
        assertTrue("the finger does not hold the list", listState.isScrollInProgress)
        val message = middleMessage()
        val top = entry(message).run { offset + size }

        framesOf(message, LONG) { assertEquals(top, entry(message).run { offset + size }) }

        assertTrue("the change let the list go", listState.isScrollInProgress)
        composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG).performTouchInput { up() }
    }

    @Test
    fun `under a finger a very tall message that becomes short keeps its top`() {
        setScreen(at = MIDDLE)
        val message = middleMessage()
        framesOf(message, tallText(lines = 400)) {}
        composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG).performTouchInput {
            down(center)
            repeat(DRAG_STEPS) { moveBy(Offset(0f, viewConfiguration.touchSlop)) }
        }
        val top = entry(message).run { offset + size }

        framesOf(message, SHORT) { assertEquals(top, entry(message).run { offset + size }) }

        assertTrue("the change let the list go", listState.isScrollInProgress)
        composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG).performTouchInput { up() }
    }

    @Test
    fun `at the newest message the newest one stays in place`() {
        setScreen(at = 0)
        val newest = entry(MESSAGES)

        framesOf(middleMessage(), LONG) { assertEquals(newest.offset, entry(MESSAGES).offset) }
    }

    @Test
    fun `a summary of a message that began above the screen is on it, whole`() {
        val long = MESSAGES - MIDDLE
        state = chat.showing(listOf(long), HUGE)
        setScreen(at = MIDDLE)
        composeRule.runOnIdle { listState.requestScrollToItem(MIDDLE, entry(long).size / 2) }
        composeRule.waitForIdle()

        framesOf(long, SHORT) {}

        val summary = entry(long)
        assertEquals("its top is not at the top of the screen", viewport(), summary.offset + summary.size)
    }

    @Test
    fun `changing back on the way turns back from where it is`() {
        setScreen(at = MIDDLE)
        val message = middleMessage()
        val start = entry(message).size
        val there = framesOf(message, LONG, frames = PART_WAY) { entry(message).size }

        val back = framesOf(message, null) { entry(message).size }

        assertTrue("it was not on its way", there.last() > start)
        val steps = (listOf(there.last()) + back).zipWithNext { a, b -> abs(b - a) }
        assertTrue("it jumped by ${steps.max()} px", steps.max() <= there.zipWithNext { a, b -> abs(b - a) }.max() * 2)
        assertEquals(start, entry(message).size)
    }

    @Test
    fun `a very tall message changes to a short text and back`() {
        for (lines in listOf(200, 400)) {
            val tall = tallText(lines)
            val message = MESSAGES - MIDDLE
            setScreen(at = MIDDLE)
            framesOf(message, SHORT) {}
            val short = entry(message).size

            framesOf(message, tall) {}
            assertTrue("$lines lines are not taller than the screen", entry(message).size > viewport())
            framesOf(message, SHORT) {}

            assertEquals("$lines lines left something behind", short, entry(message).size)
        }
    }

    @Test
    fun `a very tall message whose change turns back on the way comes to rest`() {
        for (lines in listOf(200, 400)) {
            val tall = tallText(lines)
            val message = MESSAGES - MIDDLE
            setScreen(at = MIDDLE)
            framesOf(message, tall) {}
            val height = entry(message).size

            framesOf(message, SHORT, frames = PART_WAY) {}
            framesOf(message, tall, frames = PART_WAY) {}
            framesOf(message, SHORT) {}
            framesOf(message, tall) {}

            assertEquals("$lines lines came back at another height", height, entry(message).size)
        }
    }

    @Test
    fun `a message translated off the screen is there at its new size`() {
        setScreen(at = 0)
        val message = MESSAGES - MIDDLE
        state = state.showing(listOf(message), LONG)
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { listState.requestScrollToItem(MIDDLE) }
        val heights = List(PART_WAY) { frame().let { entry(message).size } }

        assertEquals("it moved as it scrolled in", 1, heights.distinct().size)
        composeRule.mainClock.autoAdvance = true
    }

    @Test
    fun `with reduced motion the change is immediate`() {
        motion.scaleFactor = 0f
        setScreen(at = MIDDLE)
        val message = middleMessage()

        val heights = framesOf(message, LONG) { entry(message).size }

        assertTrue("it moved: $heights", heights.distinct().size <= 2)
        assertEquals(entry(message).size, heights[FRAMES_OF_A_SNAP])
    }

    @Test
    fun `screen readers hear the new text once, and the old one no longer`() {
        setScreen(at = MIDDLE)
        val message = middleMessage()

        framesOf(message, LONG, frames = PART_WAY) {
            composeRule.onNode(hasContentDescription(LONG, substring = true)).assertExists()
            composeRule.onNode(hasContentDescription(textOf(message) + ",", substring = true)).assertDoesNotExist()
        }
    }

    private fun setScreen(at: Int) {
        state = if (::listState.isInitialized) chat else state
        if (!::listState.isInitialized) {
            composeRule.setContent {
                PingogramTheme(dynamicColor = false) {
                    val listState = rememberLazyListState().also { listState = it }
                    ChatScreen(state = state, onEvent = {}, onBack = {}, listState = listState)
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { listState.requestScrollToItem(at) }
        composeRule.waitForIdle()
    }

    /** Shows [text] for [message], or its own again, and looks at each frame until it rests, or [frames] of them. */
    private fun <T> framesOf(
        message: Long,
        text: String?,
        frames: Int = Int.MAX_VALUE,
        look: () -> T,
    ): List<T> = framesOf(state.showing(listOf(message), text), frames, look)

    private fun <T> framesOf(
        next: ChatUiState,
        frames: Int = Int.MAX_VALUE,
        look: () -> T,
    ): List<T> {
        composeRule.mainClock.autoAdvance = false
        state = next
        Snapshot.sendApplyNotifications()
        val seen = List(minOf(frames, ALL_FRAMES)) { frame().let { look() } }
        if (frames >= ALL_FRAMES) {
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
        }
        return seen
    }

    private fun frame() {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    /** The messages on screen as drawn, their own animations included. */
    private fun assertNoOverlap(what: String) {
        val rows =
            listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long }.sorted().map { id ->
                composeRule.onNode(hasContentDescription("(id $id)", substring = true)).getUnclippedBoundsInRoot()
            }
        rows.zipWithNext { older, newer ->
            assertTrue(
                "$what: a message ends at ${older.bottom}, the next starts at ${newer.top}",
                older.bottom <= newer.top,
            )
        }
    }

    /** How tall the part of the list is that no bar covers. */
    private fun viewport(): Int =
        listState.layoutInfo.run { viewportSize.height - beforeContentPadding - afterContentPadding }

    private fun entry(key: Any): LazyListItemInfo = listState.layoutInfo.visibleItemsInfo.single { it.key == key }

    /** A message near the middle of the screen, with messages above and below it. */
    private fun middleMessage(): Long =
        listState.layoutInfo.visibleItemsInfo
            .mapNotNull { it.key as? Long }
            .let { it[it.size / 2] }

    private fun ChatUiState.showing(
        messages: List<Long>,
        text: String?,
    ): ChatUiState {
        if (text == null) return withContent(chat)
        val shown =
            messages.associateWith {
                BubbleTranslation.Shown(FormattedText("$text (id $it)", persistentListOf()), "es")
            }
        return withContent(chat).withTranslations(shown.toImmutableMap())
    }

    private fun ChatUiState.withContent(other: ChatUiState) = copy(content = other.content)

    /** [MESSAGES] incoming messages, newest first as the list takes them, with ids from [MESSAGES] down. */
    private fun longChat(): ChatUiState {
        val today = UiText.resource(R.string.chat_date_today)
        val items: List<ChatItem> = (MESSAGES downTo 1L).map(::bubble) + ChatItem.DateSeparator(epochDay = 1, today)
        return ChatUiState(
            header = ChatPreviewData.privateChat.header,
            content = ChatContent.Content(items.toImmutableList(), reachedStart = true, isLoadingOlder = false, null),
        )
    }

    private fun tallText(lines: Int) = List(lines) { "Line ${it + 1}" }.joinToString("\n")

    private fun textOf(id: Long) = "Message (id $id)"

    private fun bubble(id: Long): ChatItem.Bubble {
        val text = FormattedText(textOf(id), persistentListOf())
        return ChatItem.Bubble(
            id = id,
            isOutgoing = id % 2 == 0L,
            position = GroupPosition.Single,
            sender = UiText.Plain("Ada"),
            senderId = 2,
            showsSenderName = false,
            avatar = null,
            hasAvatarColumn = false,
            time = "9:41 AM",
            isEdited = false,
            status = null,
            forwardedFrom = null,
            reply = null,
            content = MessageContent.Text(text, linkPreview = null),
            contentLabel = null,
            text = text,
            spoilersRevealed = false,
            linkPreview = null,
            reactions = persistentListOf(),
            date = UiText.resource(R.string.chat_date_today),
        )
    }

    private companion object {
        const val MESSAGES = 80L

        /** An entry in the middle of the list. */
        const val MIDDLE = 30

        val LONG = "A translation that runs over a few lines, longer than the message it stands for. ".repeat(3).trim()
        const val SHORT = "Short"
        val HUGE = "A long post that fills more than the whole screen. ".repeat(60).trim()

        /** Longer than the springs take to settle. */
        const val ALL_FRAMES = 90
        const val PART_WAY = 9
        const val DRAG_STEPS = 4
        const val MIN_FRAMES = 6

        /** The frame that composes the change, and the one that ends it. */
        const val FRAMES_OF_A_SNAP = 2
    }
}
