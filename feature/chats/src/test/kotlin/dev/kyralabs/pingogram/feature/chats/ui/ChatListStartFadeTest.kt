package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The chats fade in over the loading list, at every start, without an offscreen buffer of the list's size
 * (`docs/PERFORMANCE.md` §4). A list drawn into a buffer first fades as one picture; without one, each of its drawings
 * fades on its own, so what one drawing covers shows through it on the way. The first row here is black over red.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatListStartFadeTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(ChatListPreviewData.loading)

    @Test
    fun `the chats fade in over the loading list without a buffer of their own`() {
        setScreen()

        state = ChatListPreviewData.content
        val frames = List(FRAMES) { nextFrame() }.filterNotNull()

        assertTrue("the first row never showed the red it covers: $frames", frames.any { it.red - it.green > SHOWN })
        assertEquals("the chats at rest", Color.Black, frames.last())
    }

    private fun setScreen() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatListScreen(
                    state = state,
                    onEvent = {},
                    stories = { modifier ->
                        Box(
                            modifier
                                .testTag(ROW)
                                .size(SIDE)
                                .background(Color.Red)
                                .background(Color.Black),
                        )
                    },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    /** The centre of the first row in the next frame; null while there is none. */
    private fun nextFrame(): Color? {
        composeRule.mainClock.advanceTimeByFrame()
        if (composeRule.onAllNodesWithTag(ROW).fetchSemanticsNodes().isEmpty()) return null
        val pixels = composeRule.onNodeWithTag(ROW).captureToImage().toPixelMap()
        return pixels[pixels.width / 2, pixels.height / 2]
    }

    private companion object {
        const val ROW = "row"
        val SIDE = 48.dp

        /** Enough for the default effects spring to settle. */
        const val FRAMES = 40

        /** How much redder than gray a pixel is where the red shows through; the theme's surface alone is within 0.02. */
        const val SHOWN = 0.1f
    }
}
