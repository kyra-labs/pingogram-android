package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.kyralabs.pingogram.core.ui.theme.ExpressiveMotionScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.math.abs

/** [MediaFlightStandIn] frame by frame: the still inside each frame's visible part, nothing composed. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaFlightStandInTest {
    // Declares the activity to Robolectric, as ui-test-manifest would.
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val flight = MediaFlight()
    private val specs =
        MediaFlightSpecs(
            ExpressiveMotionScheme.defaultSpatialSpec(),
            ExpressiveMotionScheme.defaultEffectsSpec(),
            ExpressiveMotionScheme.fastEffectsSpec(),
        )
    private val bubble =
        MediaFlightEnd(
            picture = Rect(40f, 100f, 360f, 340f),
            visible = Rect(80f, 100f, 320f, 340f),
            corners = MediaFlightCorners(28f, 28f, 4f, 4f),
        )
    private val viewer = MediaFlightEnd(Rect(0f, 200f, 400f, 500f))
    private lateinit var scope: CoroutineScope
    private var origin = Offset.Zero
    private var outerCompositions = 0
    private var standInCompositions = 0

    private fun show() {
        composeRule.setContent {
            SideEffect { outerCompositions++ }
            scope = rememberCoroutineScope()
            val size = with(LocalDensity.current) { BOX_WIDTH.toDp() to BOX_HEIGHT.toDp() }
            Box(Modifier.size(size.first, size.second).background(BACKGROUND).testTag(TAG)) { StandIn() }
        }
        composeRule.mainClock.autoAdvance = false
        origin =
            composeRule
                .onNodeWithTag(TAG)
                .fetchSemanticsNode()
                .layoutInfo.coordinates
                .positionInWindow()
    }

    @Composable
    private fun StandIn() {
        SideEffect { standInCompositions++ }
        MediaFlightStandIn(flight)
    }

    private fun launchFlight(block: suspend () -> Unit) {
        composeRule.runOnIdle { scope.launch(start = CoroutineStart.UNDISPATCHED) { block() } }
    }

    private fun open() = launchFlight { flight.open({ bubble.shifted(origin) }, { viewer.shifted(origin) }, specs) }

    private fun close() = launchFlight { flight.close(specs) }

    private fun step(): PixelMap {
        composeRule.mainClock.advanceTimeByFrame()
        return composeRule.onNodeWithTag(TAG).captureToImage().toPixelMap()
    }

    /** Steps until [phase] is left, returning every frame's pixels. */
    private fun stepWhile(
        phase: MediaFlightPhase,
        each: (PixelMap) -> Unit,
    ): Int {
        var frames = 0
        while (flight.phase == phase && frames < MAX_FRAMES) {
            each(step())
            frames++
        }
        assertTrue("flight still $phase after $frames frames", frames < MAX_FRAMES)
        return frames
    }

    /** The frame's visible part in the captured box's pixels: the flight's rectangles are the window's. */
    private fun visibleNow(): Rect {
        val frame = MediaFlightFrame().also { flight.frame(it) }
        return Rect(frame.visible.left, frame.visible.top, frame.visible.right, frame.visible.bottom).translate(-origin)
    }

    private fun MediaFlightEnd.shifted(by: Offset) =
        copy(picture = picture.translate(by), visible = visible.translate(by))

    private fun PixelMap.assertAt(
        x: Int,
        y: Int,
        expected: Color,
        tolerance: Float = EXACT,
    ) {
        val actual = this[x, y]
        val off =
            maxOf(abs(actual.red - expected.red), abs(actual.green - expected.green))
                .coerceAtLeast(abs(actual.blue - expected.blue))
        assertTrue("($x, $y) is $actual, expected $expected", off <= tolerance)
    }

    private fun PixelMap.assertBackground(
        x: Int,
        y: Int,
    ) {
        if (x in 0 until width && y in 0 until height) assertAt(x, y, BACKGROUND, EDGE)
    }

    private fun PixelMap.assertStillWithin(visible: Rect) {
        val cx = visible.center.x.toInt()
        val cy = visible.center.y.toInt()
        assertAt(cx, cy, STILL)
        assertBackground(visible.left.toInt() - OUTSIDE, cy)
        assertBackground(visible.right.toInt() + OUTSIDE, cy)
        assertBackground(cx, visible.top.toInt() - OUTSIDE)
        assertBackground(cx, visible.bottom.toInt() + OUTSIDE)
    }

    private fun PixelMap.assertAllBackground() {
        // Pixels near the box's top edge read darker than the background even idle (cause not found).
        for (y in SHADED until height step SAMPLE_STEP) {
            for (x in 0 until width step SAMPLE_STEP) {
                assertAt(
                    x,
                    y,
                    BACKGROUND,
                )
            }
        }
    }

    private fun frameStill(): ImageBitmap =
        ImageBitmap(STILL_WIDTH, STILL_HEIGHT).also {
            Canvas(it).drawRect(0f, 0f, STILL_WIDTH.toFloat(), STILL_HEIGHT.toFloat(), Paint().apply { color = STILL })
        }

    @Test
    fun `draws nothing while idle`() {
        flight.still = frameStill()
        show()
        step().assertAllBackground()
    }

    @Test
    fun `first frame shows the still only in the bubble's visible part and corners`() {
        flight.still = frameStill()
        show()
        open()
        val pixels = step()
        assertEquals(bubble.visible.left, visibleNow().left, 0.5f)
        pixels.assertAt(200, 220, STILL)
        pixels.assertAt(60, 220, BACKGROUND, EDGE)
        pixels.assertAt(83, 103, BACKGROUND, EDGE)
        pixels.assertAt(86, 334, STILL, EDGE)
    }

    @Test
    fun `every frame of the opening draws the still within that frame's visible rectangle`() {
        flight.still = frameStill()
        show()
        open()
        var firstWidth = 0f
        var lastWidth = 0f
        val frames =
            stepWhile(MediaFlightPhase.Opening) { pixels ->
                val visible = visibleNow()
                if (firstWidth == 0f) firstWidth = visible.width
                lastWidth = visible.width
                pixels.assertStillWithin(visible)
            }
        assertTrue("only $frames frames", frames > HANDFUL)
        assertTrue("crop did not open: $firstWidth to $lastWidth", lastWidth > firstWidth)
    }

    @Test
    fun `at rest open the still covers exactly the viewer's rectangle with square corners`() {
        flight.still = frameStill()
        show()
        open()
        stepWhile(MediaFlightPhase.Opening) {}
        val pixels = step()
        pixels.assertAt(200, 350, STILL)
        pixels.assertAt(2, 350, STILL)
        pixels.assertAt(397, 350, STILL)
        pixels.assertAt(200, 202, STILL)
        pixels.assertAt(200, 497, STILL)
        pixels.assertAt(200, 198, BACKGROUND, EDGE)
        pixels.assertAt(200, 502, BACKGROUND, EDGE)
        pixels.assertAt(1, 201, STILL)
    }

    @Test
    fun `a flight composes nothing`() {
        flight.still = frameStill()
        show()
        composeRule.waitForIdle()
        val outer = outerCompositions
        val standIn = standInCompositions
        open()
        stepWhile(MediaFlightPhase.Opening) {}
        close()
        stepWhile(MediaFlightPhase.Open) {}
        stepWhile(MediaFlightPhase.Closing) {}
        assertEquals(outer, outerCompositions)
        assertEquals(standIn, standInCompositions)
    }

    @Test
    fun `closing draws the still in each frame and ends idle with nothing drawn`() {
        flight.still = frameStill()
        show()
        open()
        stepWhile(MediaFlightPhase.Opening) {}
        close()
        stepWhile(MediaFlightPhase.Open) {}
        stepWhile(MediaFlightPhase.Closing) { pixels ->
            if (flight.frame(MediaFlightFrame())) {
                val centre = visibleNow().center
                pixels.assertAt(centre.x.toInt(), centre.y.toInt(), STILL)
            }
        }
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        step().assertAllBackground()
    }

    @Test
    fun `clearing the still mid-flight stops the drawing without composing`() {
        flight.still = frameStill()
        show()
        composeRule.waitForIdle()
        val standIn = standInCompositions
        open()
        repeat(HANDFUL) { step() }
        assertEquals(MediaFlightPhase.Opening, flight.phase)
        flight.still = null
        val pixels = step()
        assertEquals(MediaFlightPhase.Opening, flight.phase)
        pixels.assertAllBackground()
        assertEquals(standIn, standInCompositions)
    }

    private companion object {
        const val TAG = "stand-in"
        const val BOX_WIDTH = 400
        const val BOX_HEIGHT = 800
        const val STILL_WIDTH = 40
        const val STILL_HEIGHT = 30
        const val MAX_FRAMES = 300
        const val HANDFUL = 5
        const val OUTSIDE = 3
        const val SAMPLE_STEP = 20
        const val SHADED = 40
        const val EXACT = 2f / 255f
        const val EDGE = 0.1f
        val BACKGROUND = Color.Blue
        val STILL = Color.Red
    }
}
