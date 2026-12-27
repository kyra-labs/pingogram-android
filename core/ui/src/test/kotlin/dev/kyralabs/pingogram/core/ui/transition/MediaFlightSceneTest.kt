package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntOffset
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.math.abs

/**
 * A scene for the flight's host and the viewer's page: a bubble (an origin, small, top left) under a [MediaFlightHost]
 * under a page ([mediaFlightPage], large, centred), in the real host's z-order. Pixels are those of the scene's box,
 * which is [SCENE_WIDTH] by [SCENE_HEIGHT] px.
 */
abstract class MediaFlightSceneTest {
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

    protected val flight = MediaFlight()

    /** What the second bubble's picture is: filled with [OTHER_BUBBLE_PICTURE]. */
    protected var otherBubblePicture: ImageBitmap? = filled(OTHER_BUBBLE_PICTURE)

    /** What the bubble's picture is: filled with [BUBBLE_PICTURE] unless a test changes it. */
    protected var bubblePicture: ImageBitmap? = filled(BUBBLE_PICTURE)

    /** How much of its brightness the bubble takes from its picture; 0 as in light theme. */
    protected var bubbleDim = 0f

    /** Which picture on the screen the bubble is: a message's media, or a profile's. */
    protected var bubblePlace = MediaFlightPlace.Message

    /** The bubble's corners. */
    protected var bubbleShape = RoundedCornerShape(0)

    /** The message the page is for. */
    protected var pageId by mutableStateOf(MESSAGE)

    /** The chat the bubble is in, and the chat the page is for. */
    protected var bubbleChat by mutableStateOf(0L)
    protected var pageChat by mutableStateOf(0L)

    /** What the page's picture says: whether it has something to draw. */
    protected var pageShown by mutableStateOf(false)

    /** A picture the page's own origin-picture marker returns, to take over with the flying bitmap itself. */
    protected var pageOriginPicture: ImageBitmap? = null

    /** Whether the bubble of [MESSAGE] is in the composition. */
    protected var bubbleShown by mutableStateOf(true)

    /** Whether a second bubble, for [OTHER_MESSAGE], is in the composition. */
    protected var otherBubbleShown by mutableStateOf(false)

    /** What the bubble draws over its media: a box of this colour at [overlayAt], marked for the flight; null: none. */
    protected var overlayColour by mutableStateOf<Color?>(null)

    /** Where the overlay is, in the bubble's own pixels. */
    protected var overlayAt = OVERLAY_START

    /** Whether the overlay sits in a box with a layer of its own, between the bubble and itself. */
    protected var overlayLayered = false

    /** A box of this colour marked for the flight like the overlay, but outside any bubble; null: none. */
    protected var outsideOverlayColour by mutableStateOf<Color?>(null)

    /** Whether a focusable box tagged [FOCUSABLE], at [FOCUS_SPOT], is in the scene, for a test to move focus to. */
    protected var focusableShown by mutableStateOf(false)

    private var withHost = true
    private var withPageMarker = true
    private var withBars = false
    private var withPageOriginMarker = true

    /** How far the page's box is moved from the centre, in pixels. */
    protected var pageShift by mutableStateOf(IntOffset.Zero)

    /** The scene's top left in the window, in pixels. */
    protected var origin = Offset.Zero
        private set

    protected fun show(
        host: Boolean = true,
        pageMarker: Boolean = true,
        bars: Boolean = false,
        pageOriginMarker: Boolean = true,
    ) {
        withBars = bars
        withHost = host
        withPageMarker = pageMarker
        withPageOriginMarker = pageOriginMarker
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalMediaFlight provides flight) { Scene() }
            }
        }
        composeRule.mainClock.autoAdvance = false
        origin =
            composeRule
                .onNodeWithTag(SCENE)
                .fetchSemanticsNode()
                .layoutInfo.coordinates
                .positionInWindow()
    }

    @Composable
    private fun Scene() {
        val density = LocalDensity.current

        fun Int.dp() = with(density) { toDp() }
        Box(Modifier.size(SCENE_WIDTH.dp(), SCENE_HEIGHT.dp()).background(BACKGROUND).testTag(SCENE)) {
            CompositionLocalProvider(LocalMediaFlightChat provides bubbleChat) {
                if (bubbleShown) Bubble()
                if (otherBubbleShown) OtherBubble()
            }
            outsideOverlayColour?.let { OutsideOverlay(it) }
            if (focusableShown) FocusableBox()
            // The conversation's message area; its bars are drawn in the strips its padding keeps clear,
            // over the bubbles and below the flight.
            if (withBars) Bars()
            if (withHost) MediaFlightHost(flight)
            CompositionLocalProvider(LocalMediaFlightChat provides pageChat) { Page() }
        }
    }

    @Composable
    private fun Bubble() {
        val density = LocalDensity.current

        fun Int.dp() = with(density) { toDp() }
        Box(
            Modifier
                .offset { IntOffset(BUBBLE.left.toInt(), BUBBLE.top.toInt()) }
                .size(BUBBLE.width.toInt().dp(), BUBBLE.height.toInt().dp())
                .mediaOrigin(MESSAGE, bubbleShape, bubblePlace)
                .background(BUBBLE_OWN),
        ) {
            Box(
                Modifier
                    .size(
                        BUBBLE.width.toInt().dp(),
                        BUBBLE.height.toInt().dp(),
                    ).mediaOriginPicture(dim = bubbleDim) { bubblePicture },
            )
            overlayColour?.let { Overlay(it) }
        }
    }

    @Composable
    private fun OtherBubble() {
        val density = LocalDensity.current

        fun Int.dp() = with(density) { toDp() }
        Box(
            Modifier
                .offset { IntOffset(OTHER_BUBBLE.left.toInt(), OTHER_BUBBLE.top.toInt()) }
                .size(OTHER_BUBBLE.width.toInt().dp(), OTHER_BUBBLE.height.toInt().dp())
                .mediaOrigin(OTHER_MESSAGE, RoundedCornerShape(0))
                .background(OTHER_BUBBLE_OWN),
        ) {
            Box(
                Modifier
                    .size(OTHER_BUBBLE.width.toInt().dp(), OTHER_BUBBLE.height.toInt().dp())
                    .mediaOriginPicture { otherBubblePicture },
            )
        }
    }

    @Composable
    private fun BoxScope.Page() {
        val density = LocalDensity.current

        fun Int.dp() = with(density) { toDp() }
        Box(
            Modifier
                .align(Alignment.Center)
                .offset { pageShift }
                .size(PAGE.width.toInt().dp(), PAGE.height.toInt().dp())
                .mediaFlightPage(pageId)
                .background(PAGE_COLOUR),
        ) {
            if (withPageMarker) Box(Modifier.size(1.dp()).mediaFlightPagePicture { pageShown })
            if (withPageOriginMarker) Box(Modifier.size(1.dp()).mediaOriginPicture { pageOriginPicture })
        }
    }

    /** The conversation's message area; its bars are drawn in the strips its padding keeps clear, over the bubbles. */
    @Composable
    private fun Bars() {
        val density = LocalDensity.current

        fun Int.dp() = with(density) { toDp() }
        Box(
            Modifier
                .fillMaxSize()
                .sharedMediaViewport(PaddingValues(top = BAR_TOP.dp(), bottom = BAR_BOTTOM.dp()))
                .drawBehind {
                    drawRect(BAR, Offset.Zero, Size(size.width, BAR_TOP.toFloat()))
                    drawRect(BAR, Offset(0f, size.height - BAR_BOTTOM), Size(size.width, BAR_BOTTOM.toFloat()))
                },
        )
    }

    @Composable
    private fun FocusableBox() {
        val density = LocalDensity.current

        fun Float.dp() = with(density) { toInt().toDp() }
        Box(
            Modifier
                .offset { IntOffset(FOCUS_SPOT.left.toInt(), FOCUS_SPOT.top.toInt()) }
                .size(FOCUS_SPOT.width.dp(), FOCUS_SPOT.height.dp())
                .testTag(FOCUSABLE)
                .focusable(),
        )
    }

    @Composable
    private fun OutsideOverlay(colour: Color) {
        val density = LocalDensity.current

        fun Float.dp() = with(density) { toInt().toDp() }
        Box(
            Modifier
                .offset { IntOffset(OUTSIDE.left.toInt(), OUTSIDE.top.toInt()) }
                .size(OUTSIDE.width.dp(), OUTSIDE.height.dp())
                .mediaOriginOverlay()
                .background(colour),
        )
    }

    @Composable
    private fun Overlay(colour: Color) {
        val density = LocalDensity.current

        fun Float.dp() = with(density) { toInt().toDp() }
        Box(
            Modifier
                .offset { IntOffset(overlayAt.left.toInt(), overlayAt.top.toInt()) }
                .size(overlayAt.width.dp(), overlayAt.height.dp())
                .then(if (overlayLayered) Modifier.graphicsLayer {} else Modifier),
        ) {
            Box(Modifier.fillMaxSize().mediaOriginOverlay().background(colour))
        }
    }

    /** Departs from the bubble, in the caller's frame. */
    protected fun depart(id: Long = MESSAGE): Boolean =
        composeRule.runOnIdle { flight.depart(MediaFlightKey(bubbleChat, id, bubblePlace)) }

    /** One frame on, and what it drew. */
    protected fun step(): PixelMap {
        composeRule.mainClock.advanceTimeByFrame()
        return composeRule.onNodeWithTag(SCENE).captureToImage().toPixelMap()
    }

    /** Steps until [done], returning the frames' pixels; fails if it takes more than [MAX_FRAMES]. */
    protected fun stepUntil(
        done: () -> Boolean,
        each: (PixelMap) -> Unit = {},
    ): Int {
        var frames = 0
        while (!done() && frames < MAX_FRAMES) {
            each(step())
            frames++
        }
        assertTrue("not done after $frames frames", frames < MAX_FRAMES)
        return frames
    }

    /** The flight's current rectangle of the whole picture, in the scene's pixels. */
    protected fun flyingNow(): Rect {
        val frame = MediaFlightFrame().also { flight.frame(it) }
        return Rect(frame.picture.left, frame.picture.top, frame.picture.right, frame.picture.bottom).translate(-origin)
    }

    protected fun PixelMap.assertAt(
        x: Int,
        y: Int,
        expected: Color,
    ) {
        val actual = this[x, y]
        assertTrue("($x, $y) is $actual, expected $expected", actual.near(expected))
    }

    /** The scene's backdrop at ([x], [y]), under the flight's scrim (black) at its alpha now: nothing else is there. */
    protected fun PixelMap.assertBackdrop(
        x: Int,
        y: Int,
    ) {
        val keep = 1f - flight.scrim
        assertAt(x, y, Color(BACKGROUND.red * keep, BACKGROUND.green * keep, BACKGROUND.blue * keep))
    }

    protected fun PixelMap.assertNotAt(
        x: Int,
        y: Int,
        unexpected: Color,
    ) {
        val actual = this[x, y]
        assertTrue("($x, $y) is $actual, expected anything but $unexpected", !actual.near(unexpected))
    }

    private fun Color.near(other: Color) =
        maxOf(abs(red - other.red), abs(green - other.green), abs(blue - other.blue)) <= TOLERANCE

    protected fun filled(colour: Color): ImageBitmap =
        ImageBitmap(PICTURE_SIZE, PICTURE_SIZE).also {
            Canvas(
                it,
            ).drawRect(0f, 0f, PICTURE_SIZE.toFloat(), PICTURE_SIZE.toFloat(), Paint().apply { color = colour })
        }

    protected companion object {
        const val SCENE = "scene"
        const val FOCUSABLE = "focusable"
        const val MESSAGE = 7L
        const val OTHER_MESSAGE = 8L
        val KEY = MediaFlightKey(0L, MESSAGE)
        val OTHER_KEY = MediaFlightKey(0L, OTHER_MESSAGE)
        const val SCENE_WIDTH = 400
        const val SCENE_HEIGHT = 800
        const val MAX_FRAMES = 300
        const val PICTURE_SIZE = 16
        const val BAR_TOP = 200
        const val BAR_BOTTOM = 100
        const val TOLERANCE = 2f / 255f
        val BUBBLE = Rect(40f, 100f, 160f, 190f)
        val OVERLAY_START = Rect(10f, 10f, 40f, 30f)
        val OVERLAY_CENTRED = Rect(45f, 35f, 75f, 55f)
        val FOCUS_SPOT = Rect(200f, 20f, 240f, 60f)
        val OUTSIDE = Rect(350f, 20f, 380f, 40f)
        val OTHER_BUBBLE = Rect(200f, 690f, 360f, 780f)
        val PAGE = Rect(50f, 150f, 350f, 650f)
        val BACKGROUND = Color.Blue
        val BAR = Color(0xFF808080)
        val BUBBLE_PICTURE = Color.Red
        val BUBBLE_OWN = Color.Green
        val PAGE_COLOUR = Color.Yellow
        val OTHER_BUBBLE_OWN = Color.Cyan
        val OTHER_BUBBLE_PICTURE = Color.Magenta
    }
}
