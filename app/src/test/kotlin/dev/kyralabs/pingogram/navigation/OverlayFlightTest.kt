package dev.kyralabs.pingogram.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.ui.navigation.CoverBelow
import dev.kyralabs.pingogram.core.ui.navigation.OVERLAY_TEST_TAG
import dev.kyralabs.pingogram.core.ui.navigation.OverlayHost
import dev.kyralabs.pingogram.core.ui.navigation.overlay
import dev.kyralabs.pingogram.core.ui.navigation.rememberOverlayNavigator
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlightChat
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.mediaFlightPage
import dev.kyralabs.pingogram.core.ui.transition.mediaFlightPagePicture
import dev.kyralabs.pingogram.core.ui.transition.mediaOrigin
import dev.kyralabs.pingogram.core.ui.transition.mediaOriginPicture
import dev.kyralabs.pingogram.ui.ActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import dev.kyralabs.pingogram.core.navigation.ChatsRoute as Screen
import dev.kyralabs.pingogram.core.navigation.MediaViewerRoute as Picture

/**
 * An overlay registered with `media` sends that message's media out of its bubble as it is navigated to
 * (`docs/adr/0053-media-viewer-flight.md`): its content shows from the first frame, the flight ends as it leaves, and
 * without a bubble, or without `media`, it comes in as any overlay.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class OverlayFlightTest {
    @get:Rule(order = 0)
    val activityRegistration = ActivityRegistration(ComponentActivity::class.java)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val flight = MediaFlight()
    private lateinit var navController: NavHostController

    /** How many overlay contents are composed now: counted by an effect, as the semantics tree leaves early. */
    private var composed = 0

    /** How often the destination's `media` was asked for. */
    private var mediaCalls = 0

    /** The media the overlay's content sets as away once the flight is open; none unless a test sets it. */
    private var movesAwayTo: MediaFlightKey? = null

    /** Where the overlay's page box was laid out last, in the window, and how large. */
    private var pagePosition = Offset.Unspecified
    private var pageSize = IntSize.Zero
    private var overlayTaps = 0
    private var otherBubble = false

    /** The message of each overlay content that is composed now, in the order they came. */
    private val composedMessages = mutableListOf<Long>()

    /** Whether the animations of the screen below stand still ([LocalAnimationsPaused]), as that screen reads it. */
    private var belowPaused: () -> Boolean = { false }
    private var screenTaps = 0

    private fun Modifier.counting(onTap: () -> Unit) = pointerInput(Unit) { detectTapGestures { onTap() } }

    /**
     * [smallPage]: the page is a box smaller than the screen, centred, whose own colour flies with the media; otherwise
     * it fills the screen with its colour drawn behind the flying part. [bar]: the overlay also draws a bar of its own
     * colour at the top, outside the flying page. [taps]: the overlay and the screen each count their taps.
     * [withFlight]: the host has a flight. [covering]: the overlay hides the screen below.
     */
    private fun setContent(
        withMedia: Boolean = true,
        smallPage: Boolean = false,
        bar: Boolean = false,
        taps: Boolean = false,
        withFlight: Boolean = true,
        covering: Boolean = false,
    ) {
        val picture =
            ImageBitmap(PICTURE_SIZE, PICTURE_SIZE).also {
                val paint = Paint().apply { color = Color.Red }
                Canvas(it).drawRect(0f, 0f, PICTURE_SIZE.toFloat(), PICTURE_SIZE.toFloat(), paint)
            }
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val controller = rememberNavController().also { navController = it }
                val overlays = rememberOverlayNavigator(controller)
                CompositionLocalProvider(LocalMediaFlightChat provides CHAT) {
                    OverlayHost(overlays, flight = if (withFlight) flight else null) {
                        NavHost(controller, startDestination = Screen) {
                            composable<Screen> { ScreenBelow(taps, picture) }
                            overlay<Picture>(
                                media =
                                    if (withMedia) {
                                        { entry ->
                                            mediaCalls++
                                            entry.toRoute<Picture>().let { MediaFlightKey(it.chatId, it.messageId) }
                                        }
                                    } else {
                                        null
                                    },
                            ) { entry ->
                                val messageId = entry.toRoute<Picture>().messageId
                                DisposableEffect(Unit) {
                                    composed++
                                    composedMessages += messageId
                                    onDispose {
                                        composed--
                                        composedMessages -= messageId
                                    }
                                }
                                val phase = flight.phase
                                LaunchedEffect(phase) {
                                    val elsewhere = movesAwayTo
                                    if (phase == MediaFlightPhase.Open && elsewhere != null) flight.away = elsewhere
                                }
                                if (covering) CoverBelow { flight.coversBelow }
                                ViewerPage(entry.toRoute<Picture>().messageId, smallPage, bar, taps)
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    /** The screen below the overlays: the bubble of [MESSAGE] at its top left, and with [otherBubble] one under it. */
    @Composable
    private fun ScreenBelow(
        taps: Boolean,
        picture: ImageBitmap,
    ) {
        belowPaused = LocalAnimationsPaused.current
        Column(
            Modifier
                .fillMaxSize()
                .testTag(SCREEN)
                .then(if (taps) Modifier.counting { screenTaps++ } else Modifier),
        ) {
            Bubble(MESSAGE, picture)
            if (otherBubble) Bubble(OTHER_MESSAGE, picture)
        }
    }

    @Composable
    private fun Bubble(
        messageId: Long,
        picture: ImageBitmap,
    ) {
        Box(
            Modifier
                .size(BUBBLE_SIZE.dp)
                .mediaOrigin(messageId, RoundedCornerShape(CORNER.dp))
                .background(Color.Green),
        ) {
            Box(Modifier.fillMaxSize().mediaOriginPicture { picture })
        }
    }

    @Composable
    private fun ViewerPage(
        messageId: Long,
        smallPage: Boolean,
        bar: Boolean,
        taps: Boolean,
    ) {
        val size = if (smallPage) Modifier.size(PAGE_WIDTH.dp, PAGE_HEIGHT.dp) else Modifier.fillMaxSize()
        val page =
            if (smallPage) {
                Modifier.mediaFlightPage(messageId).background(PAGE_COLOUR)
            } else {
                Modifier.background(PAGE_COLOUR).mediaFlightPage(messageId)
            }
        val onOverlay = if (taps) Modifier.counting { overlayTaps++ } else Modifier
        Box(Modifier.fillMaxSize().testTag(OVERLAY).then(onOverlay), contentAlignment = Alignment.Center) {
            Box(
                size
                    .onGloballyPositioned {
                        pagePosition = it.positionInWindow()
                        pageSize = it.size
                    }.then(page),
            ) {
                Box(Modifier.size(1.dp).mediaFlightPagePicture { true })
            }
            if (bar) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(BAR_HEIGHT.dp)
                        .background(BAR_COLOUR),
                )
            }
        }
    }

    private fun open(
        messageId: Long = MESSAGE,
        chatId: Long = CHAT,
    ) = composeRule.runOnUiThread { navController.navigate(Picture(chatId = chatId, messageId = messageId)) }

    private fun frame() = composeRule.mainClock.advanceTimeByFrame()

    private fun frames(until: () -> Boolean): Int {
        var count = 0
        while (!until() && count < MAX_FRAMES) {
            frame()
            count++
        }
        assertTrue("not done after $count frames", count < MAX_FRAMES)
        return count
    }

    @Test
    fun `an overlay with media for a bubble on screen shows its content in the first frame`() {
        setContent()

        open()
        frame()

        composeRule.onNodeWithTag(OVERLAY).assertExists()
        assertEquals(KEY, flight.away)
        assertEquals(MediaFlightPhase.Opening, flight.phase)
    }

    @Test
    fun `the screen below an overlay that flies is not in the semantics tree`() {
        setContent()
        composeRule.onNodeWithTag(SCREEN).assertExists()

        open()
        frame()

        composeRule.onNodeWithTag(SCREEN).assertDoesNotExist()
    }

    @Test
    fun `leaving the back stack ends the flight and the entry goes`() {
        setContent()
        open()
        frames { flight.phase == MediaFlightPhase.Open }

        composeRule.runOnUiThread { navController.popBackStack() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        frames { flight.phase == MediaFlightPhase.Idle }

        assertNull(flight.away)
        assertEquals(0f, flight.scrim, 0f)
        composeRule.onNodeWithTag(OVERLAY).assertDoesNotExist()
        composeRule.onNodeWithTag(SCREEN).assertExists()
    }

    @Test
    fun `an overlay for a message without a bubble comes in with no flight`() {
        setContent()

        open(messageId = OTHER_MESSAGE)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertNull(flight.away)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        composeRule.onNodeWithTag(OVERLAY).assertExists()
    }

    @Test
    fun `an overlay registered without media comes in with no flight`() {
        setContent(withMedia = false)

        open()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertNull(flight.away)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        composeRule.onNodeWithTag(OVERLAY).assertExists()
    }

    private fun pop() = composeRule.runOnUiThread { navController.popBackStack() }

    private fun onScreen() = navController.currentDestination?.hasRoute<Screen>() == true

    /** Opens the viewer, lets its flight rest open, pops it and steps to the frame the flight ends in. */
    private fun popAndLand() {
        setContent()
        open()
        frames { flight.phase == MediaFlightPhase.Open }
        pop()
        frames { flight.phase == MediaFlightPhase.Idle }
    }

    @Test
    fun `popping a carried overlay flies its media back with the screen live and the content still composed`() {
        setContent()
        open()
        frames { flight.phase == MediaFlightPhase.Open }
        assertEquals(1, composed)

        pop()
        frame()

        assertEquals(MediaFlightPhase.Closing, flight.phase)
        assertEquals(KEY, flight.away)
        composeRule.onNodeWithTag(SCREEN).assertExists()
        composeRule.onNodeWithTag(OVERLAY).assertDoesNotExist()
        assertEquals("the overlay's content left the composition as it started to leave", 1, composed)
        var composedWhileClosing = 0
        frames {
            if (flight.phase == MediaFlightPhase.Closing) composedWhileClosing += composed
            flight.phase == MediaFlightPhase.Idle
        }
        assertTrue("not composed in the frames of the way back: $composedWhileClosing", composedWhileClosing > 0)
        assertNull(flight.away)
        assertTrue("not on the screen", onScreen())
        frames { composed == 0 }
        assertTrue(navController.currentBackStack.value.none { it.destination.hasRoute<Picture>() })
        composeRule.onNodeWithTag(SCREEN).assertExists()
    }

    @Test
    fun `the content of a landed overlay has left the composition one frame after the flight ends`() {
        popAndLand()
        frame()

        assertNull(flight.away)
        assertEquals("the content is composed a frame after the flight ended", 0, composed)
        assertTrue("not on the screen", onScreen())
    }

    @Test
    fun `nothing of the viewer is drawn in the frame the flight ends`() {
        popAndLand()

        val image = snapshot()
        val centre = image[image.width / 2, image.height / 2]

        assertNotEquals("the viewer's page is drawn whole in the frame the flight ended", PAGE_COLOUR, centre)
    }

    @Test
    fun `popping a carried overlay whose bubble has gone ends the flight and the entry fades out as any overlay`() {
        movesAwayTo = OTHER_KEY
        setContent()
        open()
        frames { flight.phase == MediaFlightPhase.Open && flight.away == OTHER_KEY }

        pop()
        frame()
        frame()

        assertNull(flight.away)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertEquals("the content went at once, with no fade", 1, composed)
        frames { composed == 0 }
        assertTrue("not on the screen", onScreen())
        composeRule.onNodeWithTag(SCREEN).assertExists()
        assertEquals(0f, flight.scrim, 0f)
    }

    @Test
    fun `the first frame of a flight back draws the page where it rested open`() {
        setContent(smallPage = true)
        open()
        frames { flight.phase == MediaFlightPhase.Open }
        val open = Rect(pagePosition, pageSize.toSize())
        val density = composeRule.density.density
        val bubble = Rect(Offset.Zero, Size(BUBBLE_SIZE * density, BUBBLE_SIZE * density))
        val allowed = open.union(bubble).inflate(OVERSHOOT_PX)

        pop()
        frame()

        val first = snapshot()
        val centre = first[open.center.x.toInt(), open.center.y.toInt()]
        val corner = first[(first.width * CORNER_AT).toInt(), (first.height * CORNER_AT).toInt()]
        assertTrue("the page is not drawn at its open rectangle: $centre", centre.isPage())
        assertTrue("the page is drawn at the screen's corner, shifted: $corner", !corner.isPage())

        var closing = 0
        frames {
            if (flight.phase == MediaFlightPhase.Closing) {
                closing++
                val box = snapshot().pageBounds()
                assertTrue("the page is drawn at $box, outside $allowed", box == null || allowed.contains(box))
            }
            flight.phase == MediaFlightPhase.Idle
        }
        assertTrue("no frame of the way back was seen", closing > 0)
    }

    /** The first point on a coarse grid at or below [top] that has the bar's colour; none if there is none. */
    private fun PixelMap.barPixelsBelow(top: Int) =
        (top until height step GRID)
            .flatMap { y -> (0 until width step GRID).map { x -> x to y } }
            .firstOrNull { (x, y) -> this[x, y].isBar() }

    private fun snapshot() = composeRule.onRoot().captureToImage().toPixelMap()

    private fun Color.isBar() = red > 0.3f && blue > 0.3f && green < red / 2 && abs(red - blue) < 0.1f

    @Test
    fun `a carried overlay is drawn where it was while its media flies back`() {
        setContent(bar = true)
        open()
        frames { flight.phase == MediaFlightPhase.Open }
        val open = snapshot()
        val at = Offset(open.width / 2f, BAR_HEIGHT * composeRule.density.density / 2)
        assertTrue("the bar is not drawn open", open[at.x.toInt(), at.y.toInt()].isBar())

        pop()
        var closing = 0
        frames {
            val image = snapshot()
            if (composed > 0 && flight.phase == MediaFlightPhase.Closing) {
                closing++
                val centre = image[at.x.toInt(), at.y.toInt()]
                assertTrue("closing frame $closing: the bar moved, centre is $centre", closing > 3 || centre.isBar())
                val far = image.barPixelsBelow(at.y.toInt() + FAR_PX)
                assertTrue("closing frame $closing: the bar is drawn far away, at $far", far == null)
            }
            composed == 0
        }
        assertTrue("no frame of the way back was seen", closing > 3)
    }

    @Test
    fun `a leaving carried overlay takes no tap anywhere on the screen`() {
        setContent(taps = true)
        open()
        frames { flight.phase == MediaFlightPhase.Open }
        tap(CENTRE_AT)
        tap(CORNER_END)
        assertEquals("the overlay did not take its taps", 2 to 0, overlayTaps to screenTaps)

        pop()
        frame()
        tap(CENTRE_AT)
        tap(CORNER_START)
        tap(CORNER_END)

        assertEquals("the leaving overlay took a tap", 2, overlayTaps)
        assertEquals("the screen below missed a tap", 3, screenTaps)
    }

    /** Taps at [at] of the screen's width and of its height. */
    private fun tap(at: Float) {
        composeRule.onRoot().performTouchInput { click(Offset(width * at, height * at)) }
        frame()
    }

    private fun Color.isPage() = red > 0.3f && green > 0.3f && blue < red / 2 && abs(red - green) < 0.1f

    /** The bounds of what is the page's colour in this picture, on a coarse grid; none if there is none. */
    private fun PixelMap.pageBounds(): Rect? {
        val cells =
            (0 until height step GRID).flatMap { y ->
                (0 until width step GRID)
                    .filter { x ->
                        this[x, y].isPage()
                    }.map { x -> Offset(x.toFloat(), y.toFloat()) }
            }
        return cells.takeIf { it.isNotEmpty() }?.let {
            Rect(it.minOf { c -> c.x }, it.minOf { c -> c.y }, it.maxOf { c -> c.x }, it.maxOf { c -> c.y })
        }
    }

    private fun Rect.union(other: Rect) =
        Rect(minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom))

    private fun Rect.contains(other: Rect) =
        other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

    @Test
    fun `a carried overlay does not fade at all from the frame it is popped in until it is gone`() {
        setContent(bar = true)
        open()
        frames { flight.phase == MediaFlightPhase.Open }
        assertNotNull("the bar is not drawn whole open", snapshot().wholeBarPixel())

        pop()
        var closing = 0
        frames {
            val image = snapshot()
            if (composed > 0 && flight.phase == MediaFlightPhase.Closing) {
                closing++
                assertNotNull("closing frame $closing: the overlay is not drawn whole", image.wholeBarPixel())
            }
            composed == 0
        }
        assertTrue("no frame of the way back was seen", closing > 3)
    }

    /** The first point on a coarse grid that has the bar's colour at full alpha: none while it is faded. */
    private fun PixelMap.wholeBarPixel() =
        (0 until height step GRID)
            .flatMap { y -> (0 until width step GRID).map { x -> x to y } }
            .firstOrNull { (x, y) -> this[x, y].isWholeBar() }

    private fun Color.isWholeBar() = red > WHOLE && blue > WHOLE && green < 1f - WHOLE

    @Test
    fun `the viewer of a media that has landed leaves without dropping the flight of the media sent off next`() {
        otherBubble = true
        setContent()
        open()
        frames { flight.phase == MediaFlightPhase.Open }
        pop()
        frame()
        assertEquals(MediaFlightPhase.Closing, flight.phase)
        assertEquals(KEY, flight.away)

        open(messageId = OTHER_MESSAGE)
        frames { MESSAGE !in composedMessages }

        assertEquals("the viewer of the landed media is composed", listOf(OTHER_MESSAGE), composedMessages)
        assertEquals(OTHER_KEY, flight.away)
        assertNotEquals(MediaFlightPhase.Idle, flight.phase)
        assertTrue(
            "the landed media's entry is still on the back stack",
            navController.currentBackStack.value.none {
                it.destination.hasRoute<Picture>() && it.messageId() == MESSAGE
            },
        )
        frames { flight.phase == MediaFlightPhase.Open }
        assertEquals(OTHER_KEY, flight.away)
        assertEquals(1f, flight.scrim, 0f)
        assertEquals(listOf(OTHER_MESSAGE), composedMessages)
        composeRule.onNodeWithTag(OVERLAY).assertExists()
    }

    private fun androidx.navigation.NavBackStackEntry.messageId() = toRoute<Picture>().messageId

    @Test
    fun `the screen below a viewer plays again once its media flies back with the scrim gone`() {
        setContent()
        assertFalse("paused before any overlay", belowPaused())
        open()
        frames { flight.phase == MediaFlightPhase.Open }
        assertTrue("not paused under the viewer", belowPaused())

        pop()
        val seen = mutableListOf<String>()
        var withScrim = 0
        var uncovered = 0
        frames {
            if (flight.phase == MediaFlightPhase.Closing) {
                val covered = flight.scrim > 0f
                seen += "scrim ${flight.scrim} paused ${belowPaused()}"
                if (covered) withScrim++ else uncovered++
                assertEquals("frame ${seen.size}: ${seen.last()}", covered, belowPaused())
            }
            flight.phase == MediaFlightPhase.Idle
        }

        println("flight back: $withScrim frames with a scrim, $uncovered closing with none")
        assertTrue("the scrim was gone in the first frame of the way back: $seen", withScrim > 0)
        assertTrue("the scrim never reached zero before the flight ended: $seen", uncovered > 0)
        frames { composeRule.onAllNodesWithTag(OVERLAY_TEST_TAG).fetchSemanticsNodes().isEmpty() }
        assertFalse("paused after the viewer is gone", belowPaused())
    }

    @Test
    fun `an overlay for the same message id of another chat comes in with no flight`() {
        setContent()

        open(chatId = OTHER_CHAT)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertNull(flight.away)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        composeRule.onNodeWithTag(OVERLAY).assertExists()
    }

    @Test
    fun `without a flight the media of a destination is never asked for`() {
        setContent(withFlight = false)

        open()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(0, mediaCalls)
        assertNull(flight.away)
        composeRule.onNodeWithTag(OVERLAY).assertExists()
    }

    @Test
    fun `with a flight the media of a destination is asked for once as it is navigated to`() {
        setContent()

        open()
        frames { flight.phase == MediaFlightPhase.Open }

        assertEquals(1, mediaCalls)
    }

    @Test
    fun `under an overlay that hides the screen below no bubble is an origin until the overlay leaves`() {
        setContent(covering = true)
        assertNotNull(flight.origin(KEY))

        open()
        frame()
        assertNotNull("the bubble is gone as the flight starts", flight.origin(KEY))
        frames { flight.phase == MediaFlightPhase.Open }
        frame()
        assertTrue(flight.coversBelow)
        assertNull(flight.origin(KEY))
        assertNull(flight.originPicture(KEY))

        composeRule.runOnUiThread { navController.popBackStack() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        frames { flight.phase == MediaFlightPhase.Idle }

        composeRule.onNodeWithTag(OVERLAY).assertDoesNotExist()
        assertNotNull(flight.origin(KEY))
    }

    private companion object {
        val PAGE_COLOUR = Color.Yellow
        const val SCREEN = "screen"
        const val OVERLAY = "viewer-page"
        const val MESSAGE = 7L
        const val CHAT = 1L
        const val OTHER_CHAT = 2L
        val KEY = MediaFlightKey(CHAT, MESSAGE)
        const val OTHER_MESSAGE = 8L
        val OTHER_KEY = MediaFlightKey(CHAT, OTHER_MESSAGE)
        const val BUBBLE_SIZE = 80
        const val CORNER = 12
        const val PICTURE_SIZE = 16
        const val MAX_FRAMES = 300
        const val PAGE_WIDTH = 200
        const val PAGE_HEIGHT = 300
        const val OVERSHOOT_PX = 24f
        const val CORNER_AT = 0.93f
        const val GRID = 8
        const val WHOLE = 0.98f
        val BAR_COLOUR = Color.Magenta
        const val BAR_HEIGHT = 40
        const val FAR_PX = 600
        const val CENTRE_AT = 0.5f
        const val CORNER_START = 0.05f
        const val CORNER_END = 0.95f
    }
}
