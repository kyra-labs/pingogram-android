package dev.kyralabs.pingogram.core.ui.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A dropped row settles into its place (`docs/plans/motion-expressive-plan.md` S-2, M-002): the drop is reported as
 * the finger lifts, the offset springs to 0 over several frames (in one with animations off), and a new drag takes
 * the row from where it is.
 */
@RunWith(RobolectricTestRunner::class)
class ListReorderStateTest {
    private val durationScale = TestDurationScale()

    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = durationScale)

    private lateinit var reorder: ListReorderState<Int>
    private val drops = mutableListOf<List<Int>>()
    private val haptics = RecordingHaptics()

    @Test
    fun `a drop is reported at once and the row settles into its place over several frames`() {
        setUp()
        reorder.start(ROW)
        reorder.drag(DRAG)

        reorder.end()

        assertEquals(listOf(IDS), drops)
        assertEquals(ROW, reorder.draggedId)
        val frames = composeRule.framesUntil { reorder.draggedId == null }
        assertTrue("settled in $frames frames", frames > 2)
        assertEquals(0f, reorder.offset)
    }

    @Test
    fun `the settle is on its way between the drop and the slot`() {
        setUp()
        reorder.start(ROW)
        reorder.drag(DRAG)
        reorder.end()

        composeRule.framesUntil(limit = 3) { false }

        assertTrue("midway at ${reorder.offset}", reorder.offset > 0f && reorder.offset < DRAG)
    }

    @Test
    fun `with animations off the row is in its place in the next frame`() {
        durationScale.scaleFactor = 0f
        setUp()
        reorder.start(ROW)
        reorder.drag(DRAG)
        reorder.end()

        val frames = composeRule.framesUntil { reorder.draggedId == null }

        assertTrue("settled in $frames frames", frames <= 2)
        assertEquals(0f, reorder.offset)
    }

    @Test
    fun `a drag during the settle takes the row from where it is`() {
        setUp()
        reorder.start(ROW)
        reorder.drag(DRAG)
        reorder.end()
        composeRule.framesUntil(limit = 2) { false }
        val caught = reorder.offset

        reorder.start(ROW)
        reorder.drag(MORE)
        composeRule.framesUntil(limit = 60) { false }

        assertEquals(caught + MORE, reorder.offset)
        assertEquals(ROW, reorder.draggedId)
        assertEquals(1, drops.size)
    }

    @Test
    fun `a drag of another row puts the settling one in its place`() {
        setUp()
        reorder.start(ROW)
        reorder.drag(DRAG)
        reorder.end()
        composeRule.framesUntil(limit = 2) { false }

        reorder.start(OTHER)

        assertEquals(OTHER, reorder.draggedId)
        assertEquals(0f, reorder.offset)
    }

    @Test
    fun `the drop carries on in the finger's direction`() {
        setUp()
        reorder.start(ROW)
        // Moving away from the slot, fast: the first frames still move on before it springs back.
        repeat(STEPS) { reorder.drag(STEP, uptimeMillis = it * STEP_MILLIS) }
        val dropped = reorder.offset
        reorder.end()

        val first = List(FIRST_FRAMES) { composeRule.framesUntil(limit = 1) { false }.let { reorder.offset } }

        assertTrue("first frames at $first", first.max() > dropped)
    }

    @Test
    fun `a row put down in another place is felt, in the place it came from it is not`() {
        setUp(withRows = true)
        reorder.start(ROW)
        reorder.drag(ROW_HEIGHT / 4f)
        reorder.end()
        assertFalse(AppHapticEffect.Landing in haptics.played)

        // Past the middle of the next row, and there and back.
        settle()
        moveBy(ROW_HEIGHT * 0.6f)
        reorder.end()
        assertEquals(listOf(OTHER, ROW), reorder.order)
        assertEquals(1, haptics.played.count { it == AppHapticEffect.Landing })

        settle()
        moveBy(-ROW_HEIGHT * 0.6f)
        assertEquals(listOf(ROW, OTHER), reorder.order)
        reorder.drag(ROW_HEIGHT * 0.6f)
        reorder.end()
        assertEquals(listOf(OTHER, ROW), reorder.order)
        assertEquals(1, haptics.played.count { it == AppHapticEffect.Landing })
    }

    private fun moveBy(pixels: Float) {
        reorder.start(ROW)
        reorder.drag(pixels)
        // The list lays the rows out in their new order.
        composeRule.framesUntil(limit = 1) { false }
    }

    private fun settle() {
        composeRule.framesUntil { reorder.draggedId == null }
    }

    @Test
    fun `new ids while a finger holds a row end the drag without a drop`() {
        var ids by mutableStateOf(IDS)
        setUp { ids }
        reorder.start(ROW)
        reorder.drag(DRAG)

        ids = listOf(OTHER, ROW)
        composeRule.framesUntil(limit = 1) { false }
        reorder.end()

        assertNull(reorder.draggedId)
        assertEquals(0f, reorder.offset)
        assertEquals(listOf(OTHER, ROW), reorder.order)
        assertTrue(drops.isEmpty())
    }

    @Test
    fun `a second finger that holds another row moves and drops nothing`() {
        setUp(withRows = true)
        composeRule.mainClock.autoAdvance = true

        composeRule.onRoot().performTouchInput {
            down(0, Offset(centerX, ROW_HEIGHT * 0.5f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 1)
            move()
            down(1, Offset(centerX, ROW_HEIGHT * 1.5f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 1)
            move()
            updatePointerBy(1, Offset(0f, MORE))
            move()
            up(1)
        }

        assertEquals(ROW, reorder.held)
        assertEquals(0f, reorder.offset)
        assertTrue(drops.isEmpty())
    }

    private fun setUp(
        withRows: Boolean = false,
        ids: () -> List<Int> = { IDS },
    ) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*haptics.provided()) {
                    val rows = rememberLazyListState()
                    reorder = rememberListReorderState(rows, ids(), rowKey = { it }) { drops += it }
                    if (withRows) {
                        val height = with(LocalDensity.current) { ROW_HEIGHT.toDp() }
                        LazyColumn(state = rows) {
                            items(reorder.order, key = { it }) {
                                Box(Modifier.fillMaxWidth().height(height).dragAfterLongPress(reorder, it))
                            }
                        }
                    }
                }
            }
        }
        composeRule.framesUntil(limit = 1) { false }
    }

    private companion object {
        const val ROW = 1
        const val OTHER = 2
        val IDS = listOf(ROW, OTHER)
        const val DRAG = 120f
        const val ROW_HEIGHT = 100
        const val MORE = 15f
        const val STEPS = 6
        const val STEP = 40f
        const val STEP_MILLIS = 8L
        const val FIRST_FRAMES = 3
    }
}
