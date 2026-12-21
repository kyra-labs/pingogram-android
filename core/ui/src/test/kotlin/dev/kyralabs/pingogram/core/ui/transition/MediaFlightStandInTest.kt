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
    private var bubble =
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

    private fun open() {
        // The viewer's page is laid out and has no picture of its own yet, so the still stays until it hands over.
        flight.page = MediaFlightPageNode(PAGE_MESSAGE)
        launchFlight { flight.open({ bubble.shifted(origin) }, { viewer.shifted(origin) }, specs) }
    }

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

    /** The frame's whole picture in the captured box's pixels. */
    private fun pictureNow(): Rect {
        val frame = MediaFlightFrame().also { flight.frame(it) }
        return Rect(frame.picture.left, frame.picture.top, frame.picture.right, frame.picture.bottom).translate(-origin)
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

    /**
     * The quadrant colour of [picture]'s still at box pixel ([x], [y]): the still maps onto the whole picture, so the
     * point is ((x - left) / width, (y - top) / height) of it, whatever part of the picture shows.
     */
    private fun quadrantAt(
        picture: Rect,
        x: Float,
        y: Float,
    ) = quadrant(
        left = (x - picture.left) / picture.width < HALF,
        top = (y - picture.top) / picture.height < HALF,
    )

    /** Whether the still's colour at ([x], [y]) is safe to read: in the box, a few pixels from a quadrant border. */
    private fun PixelMap.sampleable(
        picture: Rect,
        x: Float,
        y: Float,
    ) = x.toInt() in 0 until width &&
        y.toInt() in 0 until height &&
        abs(x - picture.center.x) > BORDER_MARGIN &&
        abs(y - picture.center.y) > BORDER_MARGIN

    private fun PixelMap.assertPictureAt(
        picture: Rect,
        x: Int,
        y: Int,
        tolerance: Float = EXACT,
    ) {
        assertTrue("($x, $y) is on a border of the still or outside the box", sampleable(picture, x + HALF, y + HALF))
        assertAt(x, y, quadrantAt(picture, x + HALF, y + HALF), tolerance)
    }

    /**
     * Inside [visible] the pixels are the still's at the place [picture] puts it: four points inset from the visible
     * part's corners, and four beside the picture's centre, where a picture scaled or cropped as if it were the visible
     * part has its quadrant borders somewhere else. Returns how many points it could read.
     */
    private fun PixelMap.assertPictureWithin(
        visible: Rect,
        picture: Rect,
    ): Int {
        val inset = visible.deflate(minOf(visible.width, visible.height) * INSET)
        val points =
            listOf(
                Offset(inset.left, inset.top),
                Offset(inset.right, inset.top),
                Offset(inset.left, inset.bottom),
                Offset(inset.right, inset.bottom),
            ) +
                listOf(-BESIDE, BESIDE)
                    .flatMap { dx ->
                        listOf(-BESIDE, BESIDE).map { dy -> Offset(picture.center.x + dx, picture.center.y + dy) }
                    }.filter { visible.deflate(CORNER_ROOM).contains(it) }
        var read = 0
        for (point in points) {
            if (sampleable(picture, point.x, point.y)) {
                assertAt(point.x.toInt(), point.y.toInt(), quadrantAt(picture, point.x, point.y))
                read++
            }
        }
        return read
    }

    private fun PixelMap.assertStillWithin(
        visible: Rect,
        picture: Rect,
    ): Int {
        val cx = visible.center.x.toInt()
        val cy = visible.center.y.toInt()
        val read = assertPictureWithin(visible, picture)
        assertNotBackground(cx, cy)
        assertBackground(visible.left.toInt() - OUTSIDE, cy)
        assertBackground(visible.right.toInt() + OUTSIDE, cy)
        assertBackground(cx, visible.top.toInt() - OUTSIDE)
        assertBackground(cx, visible.bottom.toInt() + OUTSIDE)
        return read
    }

    private fun PixelMap.assertNotBackground(
        x: Int,
        y: Int,
    ) {
        val actual = this[x, y]
        val off =
            maxOf(abs(actual.red - BACKGROUND.red), abs(actual.green - BACKGROUND.green))
                .coerceAtLeast(abs(actual.blue - BACKGROUND.blue))
        assertTrue("($x, $y) is the background", off > EDGE)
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

    /** Four quadrants of four colours, so a picture drawn at the wrong scale or the wrong crop shows in the pixels. */
    private fun frameStill(): ImageBitmap =
        ImageBitmap(STILL_WIDTH, STILL_HEIGHT).also {
            val canvas = Canvas(it)
            val halfWidth = STILL_WIDTH / 2f
            val halfHeight = STILL_HEIGHT / 2f
            for (left in listOf(true, false)) {
                for (top in listOf(true, false)) {
                    val x = if (left) 0f else halfWidth
                    val y = if (top) 0f else halfHeight
                    canvas.drawRect(x, y, x + halfWidth, y + halfHeight, Paint().apply { color = quadrant(left, top) })
                }
            }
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
        val picture = pictureNow()
        assertEquals(bubble.picture.left, picture.left, 0.5f)
        assertEquals(bubble.picture.width, picture.width, 0.5f)
        assertTrue("too few points read", pixels.assertStillWithin(visibleNow(), picture) >= MIN_READ)
        pixels.assertAt(60, 220, BACKGROUND, EDGE)
        pixels.assertAt(83, 103, BACKGROUND, EDGE)
        // Inside the bottom left corner's clip, in the picture's bottom left quadrant.
        pixels.assertPictureAt(picture, 86, 334, EDGE)
        // The picture's four quadrants at the places the bubble shows them: its crop leaves 40 px of each side out.
        pixels.assertAt(130, 150, quadrant(left = true, top = true))
        pixels.assertAt(270, 150, quadrant(left = false, top = true))
        pixels.assertAt(130, 290, quadrant(left = true, top = false))
        pixels.assertAt(270, 290, quadrant(left = false, top = false))
    }

    @Test
    fun `every frame of the opening draws the still within that frame's visible rectangle`() {
        flight.still = frameStill()
        show()
        open()
        var firstWidth = 0f
        var lastWidth = 0f
        var read = 0
        val frames =
            stepWhile(MediaFlightPhase.Opening) { pixels ->
                val visible = visibleNow()
                if (firstWidth == 0f) firstWidth = visible.width
                lastWidth = visible.width
                read += pixels.assertStillWithin(visible, pictureNow())
            }
        assertTrue("only $frames frames", frames > HANDFUL)
        assertTrue("only $read points read in $frames frames", read >= frames * MIN_READ)
        assertTrue("crop did not open: $firstWidth to $lastWidth", lastWidth > firstWidth)
    }

    @Test
    fun `at rest open the still covers exactly the viewer's rectangle with square corners`() {
        flight.still = frameStill()
        show()
        open()
        stepWhile(MediaFlightPhase.Opening) {}
        val pixels = step()
        // The viewer's rectangle is the picture: each quadrant at its own place, and at each corner and edge of it.
        pixels.assertAt(100, 275, quadrant(left = true, top = true))
        pixels.assertAt(300, 275, quadrant(left = false, top = true))
        pixels.assertAt(100, 425, quadrant(left = true, top = false))
        pixels.assertAt(300, 425, quadrant(left = false, top = false))
        pixels.assertAt(2, 300, quadrant(left = true, top = true))
        pixels.assertAt(397, 300, quadrant(left = false, top = true))
        pixels.assertAt(150, 202, quadrant(left = true, top = true))
        pixels.assertAt(250, 202, quadrant(left = false, top = true))
        pixels.assertAt(150, 497, quadrant(left = true, top = false))
        pixels.assertAt(250, 497, quadrant(left = false, top = false))
        pixels.assertAt(1, 201, quadrant(left = true, top = true))
        pixels.assertAt(398, 201, quadrant(left = false, top = true))
        pixels.assertAt(1, 498, quadrant(left = true, top = false))
        pixels.assertAt(398, 498, quadrant(left = false, top = false))
        pixels.assertAt(200, 198, BACKGROUND, EDGE)
        pixels.assertAt(200, 502, BACKGROUND, EDGE)
    }

    @Test
    fun `a bubble that crops its picture off-centre shows the part of the still its crop leaves, not all of it`() {
        // The crop keeps the picture's left three quarters and top five sixths: no centred crop, no whole picture.
        bubble = bubble.copy(visible = Rect(40f, 100f, 280f, 300f), corners = MediaFlightCorners(28f, 28f, 4f, 4f))
        flight.still = frameStill()
        show()
        open()
        val first = step()
        val picture = pictureNow()
        assertEquals(bubble.picture.left, picture.left, 0.5f)
        assertEquals(bubble.picture.right, picture.right, 0.5f)
        // Beside the picture's centre: a still scaled to the visible part has its borders 40 px left and 20 above.
        first.assertAt(180, 200, quadrant(left = true, top = true))
        first.assertAt(220, 200, quadrant(left = false, top = true))
        first.assertAt(180, 240, quadrant(left = true, top = false))
        first.assertAt(220, 240, quadrant(left = false, top = false))
        // The part the crop leaves out stays background, the right edge of it included.
        first.assertAt(300, 200, BACKGROUND, EDGE)
        first.assertAt(150, 320, BACKGROUND, EDGE)
        var read = 0
        val frames =
            stepWhile(MediaFlightPhase.Opening) { pixels ->
                read += pixels.assertStillWithin(visibleNow(), pictureNow())
            }
        assertTrue("only $read points read in $frames frames", read >= frames * MIN_READ)
        close()
        stepWhile(MediaFlightPhase.Open) {}
        stepWhile(MediaFlightPhase.Closing) { pixels ->
            if (flight.frame(MediaFlightFrame())) pixels.assertStillWithin(visibleNow(), pictureNow())
        }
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
        var read = 0
        var frames = 0
        stepWhile(MediaFlightPhase.Closing) { pixels ->
            if (flight.frame(MediaFlightFrame())) {
                read += pixels.assertStillWithin(visibleNow(), pictureNow())
                frames++
            }
        }
        assertTrue("only $read points read in $frames frames", frames > HANDFUL && read >= frames * MIN_READ)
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
        const val PAGE_MESSAGE = 7L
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
        const val HALF = 0.5f
        const val INSET = 0.2f
        const val BESIDE = 20f
        const val CORNER_ROOM = 30f
        const val BORDER_MARGIN = 12f
        const val MIN_READ = 2
        val BACKGROUND = Color.Blue

        fun quadrant(
            left: Boolean,
            top: Boolean,
        ) = when {
            left && top -> Color.Red
            top -> Color.Green
            left -> Color.Yellow
            else -> Color.Magenta
        }
    }
}
