package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.max
import kotlin.math.min

/**
 * The name of a chat on its way to the row's `secondaryContainer` and back (`docs/DESIGN_SYSTEM.md` §2.2 "Selected chat
 * row"), frame by frame: at every contrast but the standard one the name is light on a dark container where it was dark
 * on a light one, or the other way around, so it can't be read for a moment if it changes too soon, too late or slowly.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class RowInkTurnTest(
    private val look: Look,
) {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var selected by mutableStateOf(emptySet<Long>())
    private var pinned by mutableIntStateOf(4)

    @Test
    fun `lifted and let go, a chat's name can be read in every frame`() {
        setScreen()

        row(PINNED).performTouchInput { down(center) }
        repeat(HOLD_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        val lift = framesOf(PINNED, TURN_FRAMES)
        row(PINNED).performTouchInput { up() }
        val landing = framesOf(PINNED, SETTLE_FRAMES + TURN_FRAMES)

        assertReadable("lifted", lift)
        assertReadable("let go", landing)
    }

    @Test
    fun `selected and not anymore, a chat's name can be read in every frame`() {
        setScreen()

        for (chat in listOf(PINNED, OTHER)) {
            selected = setOf(chat, LAST)
            assertReadable("$chat selected", framesOf(chat, TURN_FRAMES))
            selected = setOf(LAST)
            assertReadable("$chat not selected anymore", framesOf(chat, TURN_FRAMES))
        }
    }

    @Test
    fun `unpinned in the hand, by another device, a chat's name gets its own color back`() {
        setScreen()
        val resting = frameOf(PINNED).name
        row(PINNED).performTouchInput { down(center) }
        repeat(HOLD_FRAMES + TURN_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        assertNotEquals(resting, frameOf(PINNED).name)

        pinned = 1

        assertEquals(resting, framesOf(PINNED, SETTLE_FRAMES + TURN_FRAMES).last().name)
    }

    /** The list shows another chat in a row that left it, selected or not. */
    @Test
    fun `scrolled into sight, a chat has its color at once, selected or not`() {
        selected = (1L..MANY).filter { it % 3 == 0L }.toSet()
        setScreen(chats = MANY)

        for (top in listOf(20, 31, 42, 20)) {
            composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(top)
            val chats = List(3) { top + 2L + it }
            val first = chats.map { frameOf(it) }
            repeat(TURN_FRAMES) {
                composeRule.mainClock.advanceTimeByFrame()
                assertEquals("frame $it, chats $chats", first, chats.map { chat -> frameOf(chat) })
            }
        }
    }

    private fun assertReadable(
        what: String,
        frames: List<Frame>,
    ) {
        assertNotEquals("$what: the row", frames.first().row, frames.last().row)
        assertNotEquals("$what: the name", frames.first().name, frames.last().name)
        val hard = frames.withIndex().filter { (_, it) -> it.contrast < MIN_CONTRAST }
        assertEquals("$what", emptyList<String>(), hard.map { (frame, it) -> "frame $frame: ${it.contrast}" })
    }

    private fun framesOf(
        chatId: Long,
        count: Int,
    ): List<Frame> =
        List(count) {
            composeRule.mainClock.advanceTimeByFrame()
            frameOf(chatId)
        }

    /** The row between its edge and its picture, and what stands out most in the name. */
    private fun frameOf(chatId: Long): Frame {
        val pixels = row(chatId).captureToImage().toPixelMap()
        val row = pixels[EDGE, pixels.height / 2]
        val name =
            (pixels.width / 5 until pixels.width / 2 step 2)
                .flatMap { x -> (pixels.height / 8 until pixels.height / 2 step 2).map { y -> pixels[x, y] } }
                .distinct()
                .maxBy { contrastRatio(it, row) }
        return Frame(row, name)
    }

    private fun setScreen(chats: Int = FEW) {
        setSystemContrast(look.contrast)
        composeRule.setContent {
            PingogramTheme(look.mode, dynamicColor = false, amoled = look.amoled) {
                ChatListScreen(state = state(selected, pinned, chats), onEvent = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun row(chatId: Long): SemanticsNodeInteraction =
        composeRule.onNode(hasContentDescription("Chat $chatId,", substring = true) and hasClickAction())

    private data class Frame(
        val row: Color,
        val name: Color,
    ) {
        val contrast = contrastRatio(name, row)
    }

    data class Look(
        val name: String,
        val mode: ThemeMode,
        val contrast: Float,
        val amoled: Boolean = false,
    ) {
        override fun toString() = name
    }

    companion object {
        private const val PINNED = 2L
        private const val OTHER = 5L
        private const val LAST = 6L

        /** Enough chats to scroll. */
        private const val MANY = 60
        private const val FEW = 6

        /** In the row, before its picture. */
        private const val EDGE = 6

        /** Until just before the long press lifts the row. */
        private const val HOLD_FRAMES = 29

        /** Until a row let go is in its place. */
        private const val SETTLE_FRAMES = 4

        /** More than the container needs. */
        private const val TURN_FRAMES = 18
        private const val MIN_CONTRAST = 2.5f

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun looks(): List<Array<Any>> =
            listOf(
                Look("light, medium contrast", ThemeMode.Light, MEDIUM_CONTRAST),
                Look("light, high contrast", ThemeMode.Light, HIGH_CONTRAST),
                Look("dark, medium contrast", ThemeMode.Dark, MEDIUM_CONTRAST),
                Look("dark, high contrast", ThemeMode.Dark, HIGH_CONTRAST),
                Look("black, medium contrast", ThemeMode.Dark, MEDIUM_CONTRAST, amoled = true),
                Look("black, high contrast", ThemeMode.Dark, HIGH_CONTRAST, amoled = true),
            ).map { arrayOf(it) }

        /** So many of the preview's chats, named by their ids, the first [pinned] of them pinned. */
        private fun state(
            selected: Set<Long>,
            pinned: Int,
            chats: Int,
        ): ChatListUiState {
            val items =
                List(chats) { ChatListPreviewData.items[it % FEW].copy(id = it + 1L) }
                    .map { it.copy(title = UiText.Plain("Chat ${it.id}"), isPinned = it.id <= pinned) }
                    .toImmutableList()
            return ChatListUiState(
                content = ChatListContent.Content(items, pinnedCount = pinned),
                selection =
                    ChatSelection(selected.toImmutableSet(), persistentListOf()).takeIf { selected.isNotEmpty() },
            )
        }

        private fun contrastRatio(
            first: Color,
            second: Color,
        ): Float {
            val lighter = max(first.luminance(), second.luminance())
            val darker = min(first.luminance(), second.luminance())
            return (lighter + 0.05f) / (darker + 0.05f)
        }
    }
}
