package dev.kyralabs.pingogram.core.ui.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.setAnimatorDurationScale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** [carriedRow] on four rows of 100 px (1 px is 1 dp here) whose containers sit 10 px in from their sides. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarriedRowTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var reorder: ListReorderState<Int>
    private val sources = (1..4).associateWith { MutableInteractionSource() }
    private val heard = mutableListOf<Interaction>()
    private val compositions = IntArray(5)
    private var enabled by mutableStateOf(true)

    /** Whether the rows have the modifier. */
    private var carries by mutableStateOf(true)

    @After
    fun turnAnimationsOn() = setAnimatorDurationScale(1f)

    @Test
    fun `a pressed row gives a little, unless it can't be moved`() {
        setUp()
        val atRest = boundsOf(2)

        val press = press(2)
        frames(40)
        assertEquals(0.975f, boundsOf(2).width / atRest.width, 0.001f)
        sources.getValue(2).tryEmit(PressInteraction.Release(press))
        frames(40)
        assertEquals(atRest, boundsOf(2))

        enabled = false
        frames(2)
        press(2)
        frames(40)
        assertEquals(atRest, boundsOf(2))
    }

    @Test
    fun `the row in the hand grows, follows the finger and is dragged until it is in its place`() {
        setUp()
        val atRest = boundsOf(2)

        // The long press lifts it with the finger still on it.
        press(2)
        frames(40)
        reorder.start(2)
        reorder.drag(30f, sideways = 110f)
        frames(40)

        val held = boundsOf(2)
        assertEquals(1.03f, held.width / atRest.width, 0.001f)
        assertEquals(atRest.center.y + 30f, held.center.y, 0.1f)
        assertEquals(atRest.center.x + 10.1f, held.center.x, 0.1f)
        assertEquals(1, heard.count { it is DragInteraction.Start })

        reorder.end()
        assertEquals(0, heard.count { it is DragInteraction.Stop })
        frames(60)
        assertEquals(atRest, boundsOf(2))
        assertEquals(1, heard.count { it is DragInteraction.Stop })
    }

    @Test
    fun `a held row that can't be moved anymore is not dragged anymore`() {
        setUp()
        reorder.start(2)
        frames(2)
        assertEquals(1, heard.count { it is DragInteraction.Start })

        carries = false
        frames(2)

        assertEquals(1, heard.count { it is DragInteraction.Stop })
    }

    @Test
    fun `the rows beside the gap move away from it and round their corners there`() {
        setUp()
        val (above, below) = boundsOf(1) to boundsOf(3)
        assertEquals(Color.Red, colorAt(3, x = 12, y = 2))

        reorder.start(2)
        frames(40)

        assertEquals(above.translate(Offset(0f, -4f)), boundsOf(1))
        assertEquals(below.translate(Offset(0f, 4f)), boundsOf(3))
        assertEquals("below the gap, above", Color.White, colorAt(3, x = 12, y = 2))
        assertEquals("below the gap, below", Color.Red, colorAt(3, x = 12, y = 97))
        assertEquals("above the gap, above", Color.Red, colorAt(1, x = 12, y = 2))
        assertEquals("above the gap, below", Color.White, colorAt(1, x = 12, y = 97))
    }

    @Test
    fun `carrying a row composes the rows only as two change places`() {
        setUp()
        reorder.start(2)
        repeat(20) {
            reorder.drag(5f)
            frames(1)
        }
        reorder.end()
        frames(60)

        assertEquals(listOf(1, 3, 2, 4), reorder.order)
        assertEquals(listOf(2, 2, 2, 2), compositions.drop(1))
    }

    @Test
    fun `with animations off the row keeps its size, and is dragged`() {
        setAnimatorDurationScale(0f)
        setUp()
        val atRest = boundsOf(2)
        press(2)
        reorder.start(2)
        reorder.drag(30f)
        frames(2)

        assertEquals(atRest.translate(Offset(0f, 30f)), boundsOf(2))
        assertTrue(heard.any { it is DragInteraction.Start })
    }

    private fun press(row: Int) = PressInteraction.Press(Offset.Zero).also { sources.getValue(row).tryEmit(it) }

    private fun boundsOf(row: Int): Rect = composeRule.onNodeWithTag("row$row").fetchSemanticsNode().boundsInRoot

    /** The color at [x] and [y] in [row], where it shows. */
    private fun colorAt(
        row: Int,
        x: Int,
        y: Int,
    ): Color {
        val place = boundsOf(row).topLeft.round()
        return composeRule.onNodeWithTag("list").captureToImage().toPixelMap()[place.x + x, place.y + y]
    }

    @Composable
    private fun Modifier.carried(
        row: Int,
        insets: PaddingValues,
    ) = carriedRow(reorder, row, sources.getValue(row), insets, enabled)

    private fun frames(count: Int) {
        composeRule.framesUntil(limit = count) { false }
    }

    private fun setUp() {
        composeRule.mainClock.autoAdvance = false
        val insets = PaddingValues(horizontal = 10.dp)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*RecordingHaptics().provided()) {
                    val list = remember { LazyListState() }
                    reorder = rememberListReorderState(list, listOf(1, 2, 3, 4), { it }, rememberRowCarry()) {}
                    LaunchedEffect(Unit) { sources.getValue(2).interactions.collect { heard += it } }
                    // Room around the rows, or the screen's edges would cut those that grow or move.
                    LazyColumn(Modifier.background(Color.White).testTag("list"), list, PaddingValues(40.dp)) {
                        items(reorder.order, key = { it }) { row ->
                            SideEffect { compositions[row]++ }
                            Box(
                                Modifier
                                    .then(if (carries) Modifier.carried(row, insets) else Modifier)
                                    .testTag("row$row")
                                    .padding(insets)
                                    .fillMaxWidth()
                                    .height(100.dp)
                                    .background(Color.Red),
                            )
                        }
                    }
                }
            }
        }
        frames(2)
    }
}
