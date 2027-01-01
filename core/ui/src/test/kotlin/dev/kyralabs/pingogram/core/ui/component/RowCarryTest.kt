package dev.kyralabs.pingogram.core.ui.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A [ListReorderState] with a [RowCarry]: four rows of 100 px (1 px is 1 dp here), with one above and more below. */
@RunWith(RobolectricTestRunner::class)
class RowCarryTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var reorder: ListReorderState<Int>
    private val list = LazyListState()
    private val drops = mutableListOf<List<Int>>()
    private val haptics = RecordingHaptics()

    @Test
    fun `past the first place the row gets heavy, and comes back with the finger`() {
        setUp()
        reorder.start(1)

        reorder.drag(-110f)
        assertEquals(-29.1f, reorder.offset, 0.1f)
        reorder.drag(-1_000f)
        assertEquals(-46f, reorder.offset, 0.1f)
        reorder.drag(1_140f)

        assertEquals(30f, reorder.offset, 0.1f)
        assertEquals(listOf(1, 2, 3, 4), reorder.order)
    }

    @Test
    fun `a finger that jumps past the group takes the row to its last place`() {
        setUp()
        reorder.start(2)

        reorder.drag(600f)

        assertEquals(listOf(1, 3, 4, 2), reorder.order)
        assertTrue("at ${reorder.offset}", reorder.offset > 40f && reorder.offset < 46f)
        assertEquals(1, haptics.played.count { it == HapticFeedbackType.SegmentTick })

        reorder.end()
        assertEquals("from where it shows", 43.5f, reorder.offset, 2f)
        settle()
        assertEquals(0f, reorder.offset)
        assertEquals(listOf(listOf(1, 3, 4, 2)), drops)
    }

    @Test
    fun `let go between two places, the row goes to the nearer one`() {
        setUp()
        reorder.start(1)
        reorder.drag(45f)
        reorder.end()
        settle()
        reorder.start(1)
        reorder.drag(55f)
        reorder.end()
        settle()

        assertEquals(listOf(listOf(1, 2, 3, 4), listOf(2, 1, 3, 4)), drops)
    }

    @Test
    fun `the list stays where it is as its first row in sight changes`() {
        setUp(firstVisible = 1)
        reorder.start(1)
        reorder.drag(110f)
        frames(2)
        assertEquals(listOf(2, 1, 3, 4), reorder.order)
        assertEquals(1 to 0, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)

        reorder.drag(-110f)
        frames(2)
        assertEquals(listOf(1, 2, 3, 4), reorder.order)
        assertEquals(1 to 0, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
    }

    private fun frames(count: Int) {
        composeRule.framesUntil(limit = count) { false }
    }

    private fun settle() {
        composeRule.framesUntil { reorder.draggedId == null }
    }

    private fun setUp(firstVisible: Int = 0) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*haptics.provided()) {
                    val carry = rememberRowCarry()
                    reorder = rememberListReorderState(list, listOf(1, 2, 3, 4), { it }, carry) { drops += it }
                    LazyColumn(state = list) {
                        items(listOf(0) + reorder.order + (5..20), key = { it }) {
                            Box(Modifier.fillMaxWidth().height(100.dp))
                        }
                    }
                }
            }
        }
        frames(1)
        list.requestScrollToItem(firstVisible)
        frames(2)
    }
}
