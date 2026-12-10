package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedMessagesScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

/**
 * The pinned messages page's list scrolls under its top bar (`docs/DESIGN_SYSTEM.md` §6 "Pinned messages bar"): the
 * title, half scrolled away, never shows over back and search, as it did through a transparent bar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PinnedPageTopBarTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the title scrolled half away goes under the top bar, not over it`() {
        lateinit var listState: LazyListState
        var barColor = Color.Unspecified
        var scrolledPx = 0
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                barColor = MaterialTheme.colorScheme.surfaceContainer
                scrolledPx = with(LocalDensity.current) { SCROLLED.dp.roundToPx() }
                listState = rememberLazyListState()
                PinnedMessagesScreen(state = CONTENT, onEvent = {}, onBack = {}, listState = listState)
            }
        }
        composeRule.runOnIdle { listState.requestScrollToItem(index = 0, scrollOffset = scrolledPx) }
        composeRule.waitForIdle()

        val back = composeRule.onNodeWithContentDescription(string(R.string.pinned_back)).getBoundsInRoot()
        val search = composeRule.onNodeWithContentDescription(string(R.string.pinned_search)).getBoundsInRoot()
        val density = composeRule.density.density
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        // Between back and search, the bar's height: only the bar's color, no part of the title.
        val others =
            (back.bottom.px(density) / 2 until back.bottom.px(density)).sumOf { y ->
                (back.right.px(density) until search.left.px(density)).count { x -> pixels[x, y] != barColor }
            }
        assertEquals("pixels of the bar that are not its color", 0, others)
    }

    private fun Dp.px(density: Float): Int = (value * density).roundToInt()

    private fun string(id: Int): String = composeRule.activity.getString(id)

    private companion object {
        /** About half the title's height: its top half under the bar, its bottom half below it. */
        const val SCROLLED = 32

        val CONTENT = PinnedMessagesPageScreenshotTest.STATES.getValue("content")
    }
}
