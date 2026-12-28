package dev.kyralabs.pingogram.core.ui.sticker

import androidx.activity.ComponentActivity
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.testing.AnimatedEmojiStatuses
import dev.kyralabs.pingogram.core.testing.AnimatedEmojiStatuses.Companion.TURN_MILLIS
import dev.kyralabs.pingogram.core.testing.AnimatedEmojiStatuses.Companion.TWO_TURNS
import dev.kyralabs.pingogram.core.testing.windowFrames
import dev.kyralabs.pingogram.core.ui.component.ComponentActivityRegistration
import dev.kyralabs.pingogram.core.ui.component.CoveringPanes
import dev.kyralabs.pingogram.core.ui.component.CoveringPanesState
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * An animated [EmojiStatus] plays twice where it comes on screen, then rests on its first frame and costs no frame
 * (`docs/PERFORMANCE.md` §4), whatever "Loop animated stickers" says: again when its screen opens or it scrolls in
 * again and when it changes, not when only the window's focus comes back.
 */
@RunWith(RobolectricTestRunner::class)
class EmojiStatusPlaysTwiceTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val statuses = AnimatedEmojiStatuses(count = 12, now = { composeRule.mainClock.currentTime })
    private var isFocused by mutableStateOf(true)
    private val screen =
        object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
    private lateinit var scope: CoroutineScope

    @Test
    fun `eight statuses play twice, then the window draws no more frames`() {
        show { Column { (1L..8L).forEach { EmojiStatus(it) } } }

        composeRule.windowFrames(TWO_TURNS_MILLIS)

        (1L..8L).forEach { assertEquals("Status $it", listOf(0) + TWO_TURNS, statuses.frames(it)) }
        assertAtRest()
    }

    @Test
    fun `of twelve statuses, those beyond eight play twice once places are free, then all rest`() {
        show { Column { (1L..12L).forEach { EmojiStatus(it) } } }

        composeRule.windowFrames(TWO_TURNS_MILLIS)
        assertEquals(List(8) { 2 }, (1L..12L).map(statuses::turns).filter { it == 2 })
        composeRule.windowFrames(TWO_TURNS_MILLIS)

        (1L..12L).forEach { assertEquals("Status $it", listOf(0) + TWO_TURNS, statuses.frames(it)) }
        assertAtRest()
    }

    @Test
    fun `with looping off they play twice too`() {
        statuses.loop.value = false
        show { EmojiStatus(1) }

        composeRule.windowFrames(TWO_TURNS_MILLIS)

        assertEquals(2, statuses.turns(1))
        assertAtRest()
    }

    @Test
    fun `another custom emoji plays on and on`() {
        val black = ColorProducer { Color.Black }
        show { CustomEmojiImage(statuses.renderer, 1, black, Modifier.size(20.dp)) }

        composeRule.windowFrames(4 * TURN_MILLIS)

        assertTrue("${statuses.turns(1)} turns", statuses.turns(1) >= 3)
    }

    @Test
    fun `the focus coming back plays the rest of its turns, and nothing once it rests`() {
        show { EmojiStatus(1) }
        composeRule.windowFrames(TURN_MILLIS / 2)
        isFocused = false
        composeRule.windowFrames(TURN_MILLIS)
        isFocused = true
        composeRule.windowFrames(TWO_TURNS_MILLIS)
        assertEquals(2, statuses.turns(1))

        isFocused = false
        composeRule.windowFrames(TURN_MILLIS)
        isFocused = true

        assertAtRest()
        assertEquals(2, statuses.turns(1))
    }

    @Test
    fun `it plays twice again when its screen starts again, from its first frame`() {
        show { EmojiStatus(1) }
        composeRule.windowFrames(TWO_TURNS_MILLIS + TURN_MILLIS)

        restartScreen()
        composeRule.windowFrames(TURN_MILLIS / 2)
        restartScreen()
        val before = statuses.frames(1).size
        composeRule.windowFrames(TWO_TURNS_MILLIS)

        assertEquals(TWO_TURNS, statuses.frames(1).drop(before))
        assertAtRest()
    }

    @Test
    fun `it plays twice again when the chat that covered the list closes`() {
        val panes = CoveringPanesState()
        show {
            scope = rememberCoroutineScope()
            CoveringPanes(panes, below = { EmojiStatus(1) }, cover = { Box(Modifier.fillMaxSize()) })
        }
        composeRule.windowFrames(TWO_TURNS_MILLIS)

        composeRule.runOnIdle { scope.launch { panes.cover(snap()) } }
        composeRule.windowFrames(TWO_TURNS_MILLIS)
        assertEquals(2, statuses.turns(1))
        composeRule.runOnIdle { scope.launch { panes.uncover(snap()) } }
        composeRule.windowFrames(TWO_TURNS_MILLIS)

        assertEquals(4, statuses.turns(1))
        assertAtRest()
    }

    @Test
    fun `it plays twice again when it scrolls in again`() {
        var item by mutableIntStateOf(0)
        show {
            val list = rememberLazyListState()
            scope = rememberCoroutineScope()
            LazyColumn(Modifier.fillMaxSize(), list) {
                items(PAGES) { index -> Box(Modifier.fillParentMaxSize()) { if (index == 0) EmojiStatus(1) } }
            }
            LaunchedEffect(item) { list.scrollToItem(item) }
        }
        composeRule.windowFrames(TWO_TURNS_MILLIS)

        item = PAGES - 1
        composeRule.windowFrames(TURN_MILLIS)
        item = 0
        composeRule.windowFrames(TWO_TURNS_MILLIS)

        assertEquals(4, statuses.turns(1))
        assertAtRest()
    }

    @Test
    fun `it plays on where its content moves, and nothing once it rests`() {
        var isMoved by mutableStateOf(false)
        show {
            val status = remember { movableContentOf { EmojiStatus(1) } }
            if (isMoved) Row { status() } else Column { status() }
        }
        composeRule.windowFrames(TURN_MILLIS / 2)

        isMoved = true
        composeRule.windowFrames(TWO_TURNS_MILLIS)
        assertEquals(listOf(0) + TWO_TURNS, statuses.frames(1))

        isMoved = false
        composeRule.windowFrames(TURN_MILLIS / 2)
        assertAtRest()
        assertEquals(listOf(0) + TWO_TURNS, statuses.frames(1))
    }

    @Test
    fun `a new status plays twice in its place`() {
        var id by mutableLongStateOf(1)
        show { EmojiStatus(id) }
        composeRule.windowFrames(TWO_TURNS_MILLIS)

        id = 2
        composeRule.windowFrames(TWO_TURNS_MILLIS)

        assertEquals(listOf(2, 2), listOf(statuses.turns(1), statuses.turns(2)))
        assertAtRest()
    }

    @Test
    fun `power saving rests it on its first frame, and it plays twice once that is off`() {
        show { EmojiStatus(1) }
        composeRule.windowFrames(TURN_MILLIS / 2)

        statuses.still.value = true
        composeRule.windowFrames(TURN_MILLIS)
        assertEquals(0, statuses.frames(1).last())
        assertAtRest()
        statuses.still.value = false
        composeRule.windowFrames(TWO_TURNS_MILLIS)

        assertEquals(2, statuses.turns(1))
        assertAtRest()
    }

    private fun show(content: @Composable () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { screen.lifecycle.currentState = Lifecycle.State.RESUMED }
        val window =
            object : WindowInfo {
                override val isWindowFocused get() = isFocused
            }
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalCustomEmoji provides statuses.renderer,
                    LocalWindowInfo provides window,
                    LocalLifecycleOwner provides screen,
                    content = content,
                )
            }
        }
    }

    private fun restartScreen() {
        composeRule.runOnUiThread { screen.lifecycle.currentState = Lifecycle.State.CREATED }
        composeRule.windowFrames(TURN_MILLIS / 2)
        composeRule.runOnUiThread { screen.lifecycle.currentState = Lifecycle.State.RESUMED }
    }

    /** The statuses show their first frame, and for three seconds neither they nor the window draw one. */
    private fun assertAtRest() {
        val before = (1L..12L).map(statuses::frames).map { it.toList() }

        val frames = composeRule.windowFrames(3 * TURN_MILLIS)

        assertEquals("Frames of the window at rest", 0, frames)
        assertEquals(before, (1L..12L).map(statuses::frames))
        assertEquals(setOf(0), before.mapNotNull { it.lastOrNull() }.toSet())
    }

    private companion object {
        /** Two turns, and time to load and to come to rest. */
        const val TWO_TURNS_MILLIS = 2 * TURN_MILLIS + 300
        const val PAGES = 4
    }
}
