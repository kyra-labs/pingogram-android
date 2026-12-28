package dev.kyralabs.pingogram.feature.chat.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedMessagesScreen
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageContent
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageEvent
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPagePreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * A lifted message that fits beside its menu shows once in every frame (`docs/DESIGN_SYSTEM.md` §6 "Message actions"):
 * as its floating copy while there is one, else in its row in the list, which draws nothing meanwhile. The message is
 * near the end, so the copy moves up out of its row's place, and wider than the menu below it, so the place shows.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class RowUnderCopyTest(
    private val page: Page,
) {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var items by mutableStateOf(listOf(NEWEST, MESSAGE, OLDER))
    private var actions by mutableStateOf<MessageActionsSheet?>(null)
    private var isPrivate by mutableStateOf(false)
    private var isMoved by mutableStateOf(false)

    /** Where the text is in the row, in the window, and the window without a menu. */
    private lateinit var inRow: Rect
    private lateinit var before: Bitmap

    @Test
    fun `it shows once in every frame as its menu opens and closes`() {
        setScreen()

        val opening = openMenu() + frames()
        closeMenu()
        val closing = frames()

        assertTrue("Out of its row's place", opening.last().text!! < inRow.top - inRow.height)
        (opening + closing).forEachIndexed(::assertShowsOnce)
        val first = opening.first { it.text != null }
        assertTrue("The first frame with it is the message in its row", first.image.isLike(before))
        assertTrue("The last frame is the message in its row", closing[closing.size - 2].image.isLike(before))
        assertTrue("And so it is without the copy", closing.last().run { text == null && image.isLike(before) })
    }

    @Test
    fun `it shows once in every frame where the menu closes as it opens`() {
        setScreen()
        for (shown in 1..FEW) {
            val opening = openMenu() + List(shown) { nextFrame() }
            closeMenu()
            val closing = frames()

            (opening + closing).forEachIndexed(::assertShowsOnce)
            assertTrue("Closed after $shown", closing.last().run { text == null && image.isLike(before) })
        }
    }

    @Test
    fun `it shows in its row and fades out there once it is deleted`() {
        setScreen()
        openMenu()
        frames()

        items = listOf(NEWEST, OLDER)
        actions = null
        val deleted = generateSequence(::nextFrame).first { it.text == null }

        assertNull("The copy is gone", deleted.text)
        assertTrue("The row shows", deleted.image.cropped(inRow).isLike(before.cropped(inRow)))
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertFalse(image().cropped(inRow).isLike(before.cropped(inRow)))
    }

    @Test
    fun `it shows once in every frame where the privacy screen hides it under its menu`() {
        setScreen()
        openMenu()
        frames()

        isPrivate = true
        val hiding = frames()
        closeMenu()
        val closing = frames()

        val hidden = closing.last()
        assertNull("The copy is gone", hidden.text)
        assertFalse("Hidden in the row", hidden.image.cropped(inRow).isLike(before.cropped(inRow)))
        val hides = hiding.indexOfFirst { it.shows(hidden.image) }
        assertTrue("Hidden in the copy after $hides frames", hides in 1..FEW)
        hiding.take(hides).forEachIndexed { index, frame -> assertShowsOnce(index, frame) }
        val rest = hiding.drop(hides) + closing
        rest.forEachIndexed { index, frame -> assertShowsOnce(index, frame, hidden.image) }
    }

    @Test
    fun `it shows once in every frame after the list gave its own row back to it`() =
        assertShowsOnceAfterScroll(listOf(NEAR))

    @Test
    fun `it shows once in every frame after other messages had its row`() =
        assertShowsOnceAfterScroll(NEAR..FAR.size step NEAR)

    /** Scrolls away over the list's entries [steps] and back at once, before and after its menu was open. */
    private fun assertShowsOnceAfterScroll(steps: Iterable<Int>) {
        items = items + FAR
        setScreen()
        steps.forEach(::scrollTo)
        val away = image()

        repeat(2) { time ->
            scrollTo(0)
            assertShowsOnceWithMenu("After $time menus")
            steps.forEach(::scrollTo)
            assertTrue("The other rows after ${time + 1} menus", image().isLike(away))
        }
        scrollTo(0)
        assertTrue("Back once more", image().isLike(before))
    }

    @Test
    fun `it shows again after its list was scrolled far away and back under its menu`() {
        items = items + FAR
        setScreen()
        openMenu()
        assertTrue("The copy stands in for it", frames().last().text != null)

        scrollTo(items.lastIndex)
        actions = null
        composeRule.waitForIdle()
        scrollTo(0)

        assertTrue(image().isLike(before))
    }

    @Test
    fun `it shows once in every frame after its page moved between one and two panes`() {
        setScreen()

        repeat(2) { time ->
            composeRule.mainClock.autoAdvance = true
            isMoved = !isMoved
            composeRule.waitForIdle()
            assertShowsOnceWithMenu("Moved ${time + 1} times")
        }
    }

    /** The message shows as before its menu, and once in every frame as that opens and closes. */
    private fun assertShowsOnceWithMenu(message: String) {
        assertTrue(message, image().isLike(before))
        composeRule.mainClock.autoAdvance = false
        val opening = openMenu() + frames()
        assertTrue("$message, the copy stands in for it", opening.last().text != null)
        closeMenu()
        (opening + frames()).forEachIndexed(::assertShowsOnce)
    }

    /** Scrolls the list to its entry [index] and waits until all is at rest, the date's pill gone too. */
    private fun scrollTo(index: Int) {
        composeRule.mainClock.autoAdvance = true
        composeRule.onNode(hasScrollToIndexAction(), useUnmergedTree = true).performScrollToIndex(index)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(AT_REST_MILLIS)
        composeRule.waitForIdle()
    }

    /** [frame] shows the message as [shown] does in its row, and nothing of it where the copy left the row's place. */
    private fun assertShowsOnce(
        index: Int,
        frame: Frame,
        shown: Bitmap = before,
    ) {
        assertTrue("Frame $index shows it at ${frame.text}", frame.shows(shown))
        val left = maxOf(inRow.top, frame.message().bottom + BELOW).toInt()..inRow.bottom.toInt()
        for (y in left) {
            val row = frame.image.getPixel(inRow.left.toInt(), y)
            val beside = frame.image.getPixel(BESIDE, y)
            assertTrue("Frame $index, $y: ${row.toHexString()}, ${beside.toHexString()}", row.isLike(beside, BLURRED))
        }
    }

    /** Whether this frame shows the message, in its copy or its row, as [shown] does in the row. */
    private fun Frame.shows(shown: Bitmap): Boolean = image.cropped(message()).isLike(shown.cropped(inRow))

    private fun Frame.message(): Rect = inRow.translate(Offset(0f, (text ?: inRow.top) - inRow.top))

    private fun setScreen() {
        composeRule.setContent {
            val page = remember { movableContentOf { Screen() } }
            if (isMoved) Box { page() } else Column { page() }
        }
        composeRule.waitForIdle()
        inRow = composeRule.onNode(ROW_TEXT, useUnmergedTree = true).fetchSemanticsNode().bounds()
        before = image()
        composeRule.mainClock.autoAdvance = false
    }

    @Composable
    private fun Screen() =
        PingogramTheme(dynamicColor = false) {
            CompositionLocalProvider(LocalPrivacyScreen provides isPrivate) {
                when (page) {
                    Page.Conversation -> {
                        val content = ChatPreviewData.content(*items.toTypedArray())
                        val state = ChatPreviewData.privateChat.copy(content = content, messageActions = actions)
                        ChatScreen(state = state, onEvent = ::onEvent, onBack = {})
                    }

                    Page.PinnedMessages -> {
                        val content = PinnedPageContent.Content(items.toImmutableList())
                        PinnedMessagesScreen(
                            state = PinnedPagePreviewData.content.copy(content = content),
                            onEvent = { if (it is PinnedPageEvent.Menu) onEvent(it.event) },
                            onBack = {},
                            actions = actions,
                        )
                    }
                }
            }
        }

    private fun onEvent(event: ChatEvent) {
        if (event is ChatEvent.ShowMessageActions) {
            actions = SHEET.copy(messageId = event.messageId)
        } else if (event is ChatEvent.DismissMessageActions) {
            actions = null
        }
    }

    /** Opens the menu with a right click, which shows no press on the message; the frames until its copy shows. */
    private fun openMenu(): List<Frame> {
        composeRule.onRoot().performMouseInput {
            moveTo(inRow.center)
            press(MouseButton.Secondary)
        }
        val frames = mutableListOf(frame())
        while (frames.last().text == null && frames.size < MOST_FRAMES) frames += nextFrame()
        return frames
    }

    private fun closeMenu() {
        composeRule.onRoot().performMouseInput { release(MouseButton.Secondary) }
        composeRule.onRoot().performTouchInput { click(bottomRight - Offset(1f, 1f)) }
    }

    /** The frames from now to when nothing has changed for a while or the menu is gone. */
    private fun frames(): List<Frame> {
        val frames = mutableListOf(frame())
        while (frames.last().text != null && frames.size < MOST_FRAMES && !frames.isAtRest()) frames += nextFrame()
        return frames
    }

    private fun List<Frame>.isAtRest() =
        size > AT_REST && takeLast(AT_REST).zipWithNext().all { (a, b) -> a.text == b.text && a.image.sameAs(b.image) }

    private fun nextFrame(): Frame {
        composeRule.mainClock.advanceTimeByFrame()
        return frame()
    }

    private fun frame(): Frame {
        val copy = composeRule.onAllNodes(COPY_TEXT, useUnmergedTree = true).fetchSemanticsNodes().singleOrNull()
        return Frame(copy?.bounds()?.top, image())
    }

    private fun image(): Bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()

    /** Where the top of the copy's text is in the window, null with no copy, and the whole window. */
    private class Frame(
        val text: Float?,
        val image: Bitmap,
    )

    enum class Page { Conversation, PinnedMessages }

    companion object {
        private const val TEXT = "Morning! I finished the draft of the talk, and I would love to hear what you think"
        private const val FEW = 4
        private const val MOST_FRAMES = 90
        private const val AT_REST = 8
        private const val AT_REST_MILLIS = 5_000L

        /** Past the bubble's padding below its text, and a column beside all bubbles. */
        private const val BELOW = 12
        private const val BESIDE = 4

        /** How many levels of 255 apart two colors still count as the same, sharp and blurred. */
        private const val SHARP = 1
        private const val BLURRED = 3
        private const val BYTE = 0xff
        private val CHANNELS = listOf(0, 8, 16)

        private val SHEET =
            ChatPreviewData.incomingMessageActions.copy(reactions = persistentListOf(), picker = null)
        private val NEWEST = ChatPreviewData.bubble(41, "Ok", time = "9:48 AM", isOutgoing = true)
        private val MESSAGE = ChatPreviewData.bubble(40, TEXT, time = "9:47 AM", isOutgoing = true)
        private val OLDER = ChatPreviewData.bubble(39, "Hi", time = "9:46 AM", sender = UiText.Plain("Ada"))

        /** The message is out of the list from this entry on; its row waits for the next message to come into view. */
        private const val NEAR = 8

        /** Messages of the same kind, whose rows the list reuses for each other. */
        private val FAR =
            List(60) { ChatPreviewData.bubble(38L - it, "Far $it", time = "9:40 AM", isOutgoing = it % 2 == 0) }

        private val IN_COPY = hasAnyAncestor(hasTestTag(LIFTED_MESSAGE_TAG))
        private val COPY_TEXT = hasText(TEXT, substring = true) and IN_COPY
        private val ROW_TEXT = hasText(TEXT, substring = true) and !IN_COPY

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun pages() = Page.entries

        /** Unclipped, in the window. */
        private fun SemanticsNode.bounds() = layoutInfo.coordinates.run { Rect(positionInWindow(), size.toSize()) }

        private fun Bitmap.cropped(to: Rect): Bitmap =
            Bitmap.createBitmap(this, to.left.toInt(), to.top.toInt(), to.width.toInt(), to.height.toInt())

        private fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

        private fun Bitmap.isLike(other: Bitmap): Boolean {
            val others = other.pixels()
            return pixels().withIndex().all { (at, color) -> color.isLike(others[at], SHARP) }
        }

        private fun Int.isLike(
            other: Int,
            levels: Int,
        ) = CHANNELS.all { abs((this shr it and BYTE) - (other shr it and BYTE)) <= levels }
    }
}
