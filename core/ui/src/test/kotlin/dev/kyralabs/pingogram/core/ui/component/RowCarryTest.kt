package dev.kyralabs.pingogram.core.ui.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.setAnimatorDurationScale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs

/** A [ListReorderState] with a [RowCarry]: four rows of 100 px (1 px is 1 dp here), with one above and more below. */
@RunWith(RobolectricTestRunner::class)
class RowCarryTest {
    private val durationScale = TestDurationScale()

    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = durationScale)

    private lateinit var reorder: ListReorderState<Int>
    private lateinit var carry: RowCarry
    private val list = LazyListState()
    private var ids by mutableStateOf(listOf(1, 2, 3, 4))
    private val drops = mutableListOf<List<Int>>()
    private val haptics = RecordingHaptics()

    @After
    fun turnAnimationsOn() = setAnimatorDurationScale(1f)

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
    }

    @Test
    fun `a thrown row lands where its speed takes it, and is felt as it arrives`() {
        setUp()
        reorder.start(3)
        throwBy(-8f)
        assertEquals(listOf(1, 2, 3, 4), reorder.order)

        reorder.end()

        assertEquals(listOf(listOf(3, 1, 2, 4)), drops)
        assertEquals("where it was let go", 160f, reorder.offset, 1f)
        assertFalse(AppHapticEffect.Landing in haptics.played)
        settle()
        assertEquals(1, haptics.played.count { it == AppHapticEffect.Landing })
        assertEquals(0f, reorder.offset)
    }

    @Test
    fun `a row let go without speed, or after a stop, goes to the nearest place`() {
        setUp()
        reorder.start(1)
        reorder.drag(45f)

        reorder.end()
        settle()
        reorder.start(1)
        // As fast as a throw, but the finger stands still before it lets go.
        throwBy(8f)
        reorder.end(uptimeMillis = 300)

        assertEquals(List(2) { listOf(1, 2, 3, 4) }, drops)
        assertFalse(AppHapticEffect.Landing in haptics.played)
    }

    @Test
    fun `the group opens around the row, and closes once it is in its place`() {
        setUp()
        reorder.start(2)
        frames(40)
        assertEquals(1f, carry.liftOf(2), 0.01f)
        assertEquals(0f, carry.liftOf(1))
        // The rows on both sides, so that none covers the next one; only those beside the gap have it at their corners.
        assertEquals(listOf(-4f, 0f, 4f, 4f), shifts())
        assertEquals(listOf(-1f, 0f, 1f, 0f), (1..4).map(carry::gapAt))

        reorder.drag(100f)
        frames(40)
        assertEquals(listOf(-4f, 0f, -4f, 4f), shifts())
        assertEquals(listOf(0f, 0f, -1f, 1f), (1..4).map(carry::gapAt))

        reorder.end()
        settle()
        frames(40)
        assertEquals(0f, carry.liftOf(2))
        assertEquals(listOf(0f, 0f, 0f, 0f), shifts())
    }

    @Test
    fun `a landing row pushes the next one in its direction, and that one the one after`() {
        setUp()
        reorder.start(1)
        throwBy(4f)
        reorder.end()
        assertEquals(listOf(2, 1, 3, 4), reorder.order)

        // Without the gap, which closes meanwhile; the last row moves with the one before, which is beside it.
        val besides = listOf(2 to 2, 3 to 3, 4 to 3)
        val pushed =
            List(60) { frames(1).let { besides.map { (row, beside) -> carry.shiftOf(row) - 4 * carry.gapAt(beside) } } }

        val (above, next, afterNext) = List(3) { row -> pushed.maxOf { it[row] } }
        assertTrue("next $next", next > 0.3f)
        assertEquals(0.45f * next, afterNext, 0.05f)
        assertEquals(0f, above, 0.001f)
    }

    @Test
    fun `a row that leaves the list before it lands pushes nothing`() {
        setUp()
        reorder.start(1)
        reorder.drag(90f)
        reorder.end()

        ids = listOf(2, 3, 4)
        settle()
        frames(40)

        assertEquals(0f, carry.liftOf(1))
        assertEquals(listOf(0f, 0f, 0f, 0f), shifts())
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

    @Test
    fun `near the list's edge it scrolls by itself, until the end of the group is in sight`() {
        setUp(firstVisible = 3)
        reorder.start(4, grip = 50f)
        // The finger goes from 150 to 30 px below the list's upper edge, and stays there.
        reorder.drag(-120f)
        assertEquals(listOf(1, 2, 4, 3), reorder.order)

        frames(200)

        assertEquals(listOf(4, 1, 2, 3), reorder.order)
        assertEquals(1, list.firstVisibleItemIndex)
        assertTrue("at ${reorder.offset}", reorder.offset in -46f..0f)
        reorder.end()
        settle()
        assertEquals(listOf(listOf(4, 1, 2, 3)), drops)
    }

    @Test
    fun `a row only held near the list's edge does not scroll it`() {
        setUp(firstVisible = 3)
        reorder.start(3, grip = 20f)
        reorder.drag(-3f)
        frames(40)
        reorder.end()
        settle()

        assertEquals(3 to 0, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
        assertEquals(listOf(listOf(1, 2, 3, 4)), drops)
    }

    @Test
    fun `to the side a row follows only a little, and comes back once let go`() {
        setUp()
        reorder.start(1)

        reorder.drag(0f, sideways = 110f)
        assertEquals(10.1f, carry.sideways.value, 0.1f)
        reorder.drag(0f, sideways = -1_110f)
        assertEquals(-16f, carry.sideways.value, 0.1f)

        reorder.end()
        frames(40)
        assertEquals(0f, carry.sideways.value)
    }

    @Test
    fun `a refused drop takes the list's own order back`() {
        setUp()
        reorder.start(1, isFelt = false)
        reorder.drag(110f)
        reorder.end()
        assertEquals(listOf(2, 1, 3, 4), reorder.order)

        reorder.takeBack()

        assertEquals(listOf(1, 2, 3, 4), reorder.order)
        assertFalse(HapticFeedbackType.LongPress in haptics.played)
    }

    @Test
    fun `a finger that holds another row leaves the held one in the hand`() {
        setUp()
        reorder.start(1)
        reorder.drag(20f)

        reorder.start(4)

        assertEquals(1, reorder.held)
        assertEquals(20f, reorder.offset, 0.5f)
        assertEquals(1, haptics.played.count { it == HapticFeedbackType.LongPress })
    }

    @Test
    fun `an order refused while the row is on its way sends it back from where it shows`() {
        setUp()
        reorder.start(1, isFelt = false)
        reorder.drag(110f)
        reorder.end()

        val tops = topsOf(1, frames = 40) { if (it == 2) reorder.takeBack() }

        assertEquals(listOf(1, 2, 3, 4), reorder.order)
        assertGlides(tops, from = 210f, to = 100f)
        assertFalse(AppHapticEffect.Landing in haptics.played)
    }

    @Test
    fun `another order of the list while the row is on its way takes it along from where it shows`() {
        setUp()
        reorder.start(4)
        throwBy(-10f)
        reorder.end()
        assertEquals(listOf(1, 4, 2, 3), reorder.order)

        // Another device moved it to the top meanwhile.
        val tops = topsOf(4, frames = 40) { if (it == 2) ids = listOf(4, 1, 2, 3) }

        assertEquals(listOf(4, 1, 2, 3), reorder.order)
        assertGlides(tops, from = 350f, to = 100f)
        assertEquals(1, haptics.played.count { it == AppHapticEffect.Landing })
    }

    @Test
    fun `with animations off nothing is lifted or moves aside, and the order changes`() {
        setAnimatorDurationScale(0f)
        durationScale.scaleFactor = 0f
        setUp()
        reorder.start(1)
        reorder.drag(110f)
        frames(2)
        assertEquals(0f, carry.liftOf(1))
        assertEquals(listOf(0f, 0f, 0f, 0f), shifts())

        reorder.end()
        frames(2)

        assertNull(reorder.draggedId)
        assertEquals(listOf(listOf(2, 1, 3, 4)), drops)
        assertEquals(1, haptics.played.count { it == AppHapticEffect.Landing })
    }

    private fun shifts() = (1..4).map(carry::shiftOf)

    /** Five moves of the held row by [step], 8 ms apart. */
    private fun throwBy(step: Float) = repeat(5) { reorder.drag(step, uptimeMillis = it * 8L) }

    /** Where row [id] shows in each of the next [frames], after [each] of them. */
    private fun topsOf(
        id: Int,
        frames: Int,
        each: (frame: Int) -> Unit,
    ) = List(frames) { frame ->
        each(frame)
        frames(1)
        val place = list.layoutInfo.visibleItemsInfo.first { it.key == id }
        place.offset + if (reorder.draggedId == id) reorder.offset else 0f
    }

    /** That a row at these tops went [from] one place [to] another, and nowhere jumped by half a row. */
    private fun assertGlides(
        tops: List<Float>,
        from: Float,
        to: Float,
    ) {
        assertEquals("$tops", from, tops.first(), 25f)
        assertEquals("$tops", to, tops.last(), 0.5f)
        assertTrue("$tops", tops.zipWithNext().all { (one, next) -> abs(next - one) < 50f })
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
                    carry = rememberRowCarry()
                    reorder = rememberListReorderState(list, ids, { it }, carry) { drops += it }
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
