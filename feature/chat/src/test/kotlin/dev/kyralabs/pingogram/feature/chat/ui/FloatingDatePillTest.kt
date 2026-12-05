package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The date pill over the messages and its search button (owner decision 2026-12-04): they show and hide together,
 * stay a moment after the list stops and while the button is held, the pill centred and the button after its end.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class FloatingDatePillTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val listState = LazyListState()
    private var searches = 0

    @Test
    fun `scrolling shows the date and the search button, which opens search`() {
        setPill()

        scrollAndStop()
        pill().assertExists()
        search().assertExists()
        composeRule.assertAccessible()
        search().performClick()

        assertEquals(1, searches)
    }

    @Test
    fun `both stay a moment after the list stops, then leave together`() {
        setPill()

        scrollAndStop()
        composeRule.mainClock.advanceTimeBy(LINGER_MILLIS - MARGIN_MILLIS)
        pill().assertExists()
        search().assertExists()
        composeRule.mainClock.advanceTimeBy(FADE_MILLIS)

        pill().assertDoesNotExist()
        search().assertDoesNotExist()
    }

    @Test
    fun `holding the search button keeps both`() {
        setPill()

        scrollAndStop()
        search().performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(LINGER_MILLIS + FADE_MILLIS)
        pill().assertExists()
        search().assertExists()
        search().performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(FADE_MILLIS)

        pill().assertDoesNotExist()
    }

    @Test
    fun `without search the date shows alone`() {
        setPill(searchable = false)

        scrollAndStop()

        pill().assertExists()
        search().assertDoesNotExist()
    }

    @Test
    fun `the pill stays centred, the button after its end`() {
        setPill()

        scrollAndStop()

        assertTrue(search().getBoundsInRoot().left > centredPill().right)
    }

    @Test
    fun `right to left, the button sits left of the pill`() {
        setPill(layoutDirection = LayoutDirection.Rtl)

        scrollAndStop()

        assertTrue(search().getBoundsInRoot().right < centredPill().left)
    }

    private fun setPill(
        searchable: Boolean = true,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        val items = List(ENTRIES) { ChatItem.DateSeparator(it.toLong(), UiText.Plain(DATE)) }.toImmutableList()
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                PingogramTheme(dynamicColor = false) {
                    Box(Modifier.fillMaxSize()) {
                        LazyColumn(Modifier.fillMaxSize().testTag(LIST), listState) {
                            items(items) { Text(it.key.toString(), Modifier.fillMaxWidth().height(ENTRY_HEIGHT.dp)) }
                        }
                        FloatingDatePill(
                            items = items,
                            listState = listState,
                            top = remember { mutableIntStateOf(0) },
                            modifier = Modifier.align(Alignment.TopCenter),
                            onSearch = { searches += 1 }.takeIf { searchable },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    /** A drag, held for a few frames, then let go; the frames until the list has stopped (any fling included). */
    private fun scrollAndStop() {
        composeRule.onNodeWithTag(LIST).performTouchInput {
            down(center)
            moveBy(Offset(0f, -DRAG_PX), delayMillis = DRAG_MILLIS)
            moveBy(Offset(0f, -DRAG_PX), delayMillis = DRAG_MILLIS)
        }
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue(listState.isScrollInProgress)
        composeRule.onNodeWithTag(LIST).performTouchInput { up() }
        repeat(MAX_FRAMES) {
            if (listState.isScrollInProgress) composeRule.mainClock.advanceTimeByFrame()
        }
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun pill() = composeRule.onNodeWithText(DATE)

    /** The pill's bounds, once checked to be centred in the window. */
    private fun centredPill(): DpRect {
        val width = composeRule.onRoot().getBoundsInRoot().right
        val pill = pill().getBoundsInRoot()
        assertEquals((width - pill.right).value, pill.left.value, PX)
        return pill
    }

    private fun search() =
        composeRule.onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(R.string.search_open))

    private companion object {
        const val LIST = "list"
        const val DATE = "Monday, March 17"
        const val ENTRIES = 100
        const val ENTRY_HEIGHT = 80
        const val DRAG_PX = 100f
        const val DRAG_MILLIS = 200L
        const val MAX_FRAMES = 300
        const val MARGIN_MILLIS = 200L

        /** FloatingDatePill's linger. */
        const val LINGER_MILLIS = 1_500L

        /** Long enough for the effects spring's fade to end. */
        const val FADE_MILLIS = 1_000L

        /** A pixel at xxhdpi, in dp. */
        const val PX = 0.5f
    }
}
