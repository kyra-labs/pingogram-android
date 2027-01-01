package dev.kyralabs.pingogram.feature.chats.ui

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * A pinned chat in the hand has its container's plain color, without Material's state layers, and all of them again
 * once it is in its place (`docs/DESIGN_SYSTEM.md` §5 "Carried rows").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PinnedChatRippleTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var inputModes: InputModeManager
    private var container = Color.Unspecified

    @Before
    fun setScreen() {
        val items =
            ChatListPreviewData.items
                .mapIndexed { index, item -> item.copy(title = UiText.Plain("Chat ${item.id}"), isPinned = index < 4) }
                .toImmutableList()
        composeRule.setContent {
            inputModes = LocalInputModeManager.current
            PingogramTheme(dynamicColor = false) {
                container = MaterialTheme.colorScheme.secondaryContainer
                ChatListScreen(
                    state = ChatListUiState(content = ChatListContent.Content(items, pinnedCount = 4)),
                    onEvent = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    @Test
    fun `a press shows again after a move`() {
        move()
        frames(SETTLED)
        assertFalse(isPressShown())

        row().performTouchInput { down(center) }
        frames(PRESSED)

        assertTrue(isPressShown())
    }

    @Test
    fun `a finger that catches the row on its way shows its press as the row is in its place`() {
        move()
        frames(2)

        row().performTouchInput { down(center) }
        frames(PRESSED)

        assertTrue(isPressShown())
    }

    @Test
    fun `under a mouse, a chat has its layer before and after a move, and none in the hand`() {
        row().performMouseInput { moveTo(center) }
        frames(SETTLED)
        val hovered = pixels()

        row().performMouseInput { press() }
        frames(HELD)
        assertEquals(container, pixels().last())
        row().performMouseInput { moveBy(Offset(0f, WAY)) }
        frames(3)
        row().performMouseInput { release() }
        frames(SETTLED)

        assertEquals(hovered, pixels())
        row(OTHER).performMouseInput { moveTo(center) }
        frames(SETTLED)
        assertNotEquals(hovered, pixels())
    }

    @Test
    fun `a focused chat has its ring again after a move`() {
        val resting = pixels()
        composeRule.runOnUiThread { inputModes.requestInputMode(InputMode.Keyboard) }
        row().requestFocus()
        frames(SETTLED)
        val focused = pixels()
        assertNotEquals(resting, focused)

        move()
        frames(SETTLED)

        assertEquals(focused, pixels())
    }

    /** Holds the chat, moves it a little and lets it go. */
    private fun move() {
        row().performTouchInput { down(center) }
        frames(HELD)
        row().performTouchInput { moveBy(Offset(0f, WAY)) }
        frames(3)
        row().performTouchInput { up() }
    }

    private fun frames(count: Int) =
        repeat(count) {
            composeRule.mainClock.advanceTimeByFrame()
            // Android's ripple runs on the main looper.
            ShadowLooper.idleMainLooper(FRAME_MILLIS, TimeUnit.MILLISECONDS)
        }

    private fun row(chatId: Long = HELD_CHAT): SemanticsNodeInteraction =
        composeRule.onNode(hasContentDescription("Chat $chatId,", substring = true) and hasClickAction())

    /** The row's pixels at its left edge, where nothing but the container and what is drawn over it shows. */
    private fun pixels(): List<Color> {
        val map = row().captureToImage().toPixelMap()
        return (map.height / 4..map.height / 2).flatMap { y -> (0..EDGE).map { x -> map[x, y] } }
    }

    /** Whether Android's ripple, which Robolectric doesn't draw, is told of a press. */
    private fun isPressShown(view: View = composeRule.activity.window.decorView): Boolean =
        if (view.javaClass.simpleName == "RippleHostView") {
            view.background?.state?.contains(android.R.attr.state_pressed) == true
        } else {
            view is ViewGroup && (0 until view.childCount).any { isPressShown(view.getChildAt(it)) }
        }

    private companion object {
        const val HELD_CHAT = 2L
        const val OTHER = 6L

        /** Right of the row's edge, and left of its picture. */
        const val EDGE = 8

        /** Less than half of a row. */
        const val WAY = 40f
        const val FRAME_MILLIS = 16L

        /** Until the long press lifted the row and its container has its color. */
        const val HELD = 60
        const val PRESSED = 28
        const val SETTLED = 80
    }
}
