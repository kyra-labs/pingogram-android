package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.navigation.ChatsRoute
import dev.kyralabs.pingogram.core.navigation.MediaViewerRoute
import dev.kyralabs.pingogram.core.ui.navigation.OverlayHost
import dev.kyralabs.pingogram.core.ui.navigation.overlay
import dev.kyralabs.pingogram.core.ui.navigation.rememberOverlayNavigator
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlightChat
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightEnd
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightHold
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightSpecs
import dev.kyralabs.pingogram.core.ui.transition.mediaFlightPage
import dev.kyralabs.pingogram.core.ui.transition.mediaOrigin
import dev.kyralabs.pingogram.core.ui.transition.mediaOriginPicture
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import dev.kyralabs.pingogram.feature.media.ui.preview.PreviewImages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * The viewer's side of a media's flight (`docs/adr/0053-media-viewer-flight.md`): the screen draws no scrim of its own
 * while a media is away, and the page, fitted in the viewer, is where the flight ends and takes it over. A swipe on a
 * viewer that rests open writes the finger's hold to the flight, which springs back to none on a short swipe and stays
 * where it was let go on one that closes the viewer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class MediaViewerFlightTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val flight = MediaFlight()
    private val specs =
        MediaFlightSpecs(
            spring(),
            spring(),
            spring(),
        )
    private lateinit var navController: NavHostController

    private var content by mutableStateOf<MediaViewerUiState>(MediaPreviewData.photo)
    private lateinit var scope: CoroutineScope

    private fun showScreen(state: MediaViewerUiState = MediaPreviewData.photo) {
        content = state
        composeRule.setContent {
            scope = rememberCoroutineScope()
            CompositionLocalProvider(LocalInspectionMode provides true, LocalMediaFlight provides flight) {
                PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                    PreviewImages {
                        Box(Modifier.fillMaxSize().background(BACKDROP)) {
                            MediaViewerScreen(state = content, onEvent = {}, onBack = {})
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun pixels(): PixelMap = composeRule.onRoot().captureToImage().toPixelMap()

    private fun PixelMap.isBackdropAt(
        x: Int,
        y: Int,
    ): Boolean {
        val actual = this[x, y]
        return maxOf(
            abs(actual.red - BACKDROP.red),
            abs(actual.green - BACKDROP.green),
            abs(actual.blue - BACKDROP.blue),
        ) <
            TOLERANCE
    }

    @Test
    fun `the screen draws its scrim while no media is away`() {
        showScreen()

        val pixels = pixels()

        assertTrue("scrim missing above the photo", !pixels.isBackdropAt(pixels.width / 2, pixels.height / ABOVE_PHOTO))
    }

    @Test
    fun `the screen draws no scrim of its own while its media is away`() {
        flight.away = KEY
        showScreen()

        val pixels = pixels()

        assertTrue("scrim drawn above the photo", pixels.isBackdropAt(pixels.width / 2, pixels.height / ABOVE_PHOTO))
    }

    @Test
    fun `the scrim is back once the media is no longer away`() {
        flight.away = KEY
        showScreen()

        flight.away = null
        composeRule.waitForIdle()

        assertTrue("scrim missing", !pixels().isBackdropAt(pixels().width / 2, pixels().height / ABOVE_PHOTO))
    }

    /** Pixels of [bounds] that differ between this capture and [other]. */
    private fun PixelMap.differences(
        other: PixelMap,
        bounds: Rect,
    ): Int {
        var differing = 0
        for (y in bounds.top.toInt() until bounds.bottom.toInt()) {
            for (x in bounds.left.toInt() until bounds.right.toInt()) {
                val a = this[x, y]
                val b = other[x, y]
                if (maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue)) >= TOLERANCE) differing++
            }
        }
        return differing
    }

    @Test
    fun `what is shown over the media is drawn at the flight's fade, not at all before it and whole once open`() {
        flight.away = VIDEO_KEY
        val waiting = MediaPreviewData.videoWaitingForTap
        showScreen(waiting)
        val bounds =
            composeRule
                .onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(R.string.media_play))
                .fetchSemanticsNode()
                .boundsInRoot
        assertEquals(0f, flight.fade, 0f)
        val faded = pixels()

        // The same page with no play button, at the same fade: what the button's place shows without it.
        content = waiting.copy(playback = waiting.playback?.copy(waitsForTap = false))
        composeRule.waitForIdle()
        val without = pixels()
        assertEquals("the button shows at a fade of 0", 0, faded.differences(without, bounds))

        content = waiting
        composeRule.runOnIdle { scope.launch { flight.open({ null }, { null }, specs) } }
        composeRule.waitForIdle()
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertEquals(1f, flight.fade, 0f)
        assertTrue("the button is not drawn once open", pixels().differences(without, bounds) > 0)
    }

    @Test
    fun `a page picture that is shown but not yet opaque does not take the still over, and does once it is`() {
        val alpha = Animatable(1f)
        composeRule.setContent {
            scope = rememberCoroutineScope()
            CompositionLocalProvider(LocalInspectionMode provides true, LocalMediaFlight provides flight) {
                PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                    PreviewImages {
                        Box(Modifier.size(PAGE_SIZE.dp).mediaFlightPage(MESSAGE)) {
                            ViewerImage(fileId = 1, widthPx = PAGE_SIZE, heightPx = PAGE_SIZE, alpha = alpha)
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        val still = ImageBitmap(1, 1)
        flight.away = KEY
        flight.still = still
        composeRule.runOnIdle {
            scope.launch {
                alpha.snapTo(HALF)
                flight.open(
                    { MediaFlightEnd(Rect(0f, 0f, FROM, FROM)) },
                    { MediaFlightEnd(Rect(0f, 0f, PAGE_SIZE.toFloat(), PAGE_SIZE.toFloat())) },
                    specs,
                )
            }
        }

        repeat(FADE_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            pixels()
        }
        assertEquals(MediaFlightPhase.Opening, flight.phase)
        assertSame("taken over by a picture that is half there", still, flight.still)

        composeRule.runOnIdle { scope.launch { alpha.snapTo(1f) } }
        repeat(FADE_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            pixels()
        }

        assertNull(flight.still)
    }

    private fun showOverlay(
        viewer: @Composable () -> Unit = {
            MediaViewerScreen(
                state = MediaPreviewData.photo,
                onEvent = {},
                onBack = {},
            )
        },
    ) {
        val bubble =
            ImageBitmap(PICTURE_SIZE, PICTURE_SIZE).also {
                val paint = Paint().apply { color = Color.Red }
                Canvas(it).drawRect(0f, 0f, PICTURE_SIZE.toFloat(), PICTURE_SIZE.toFloat(), paint)
            }
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalMediaFlightChat provides CHAT) {
                PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                    PreviewImages {
                        val controller = rememberNavController().also { navController = it }
                        val overlays = rememberOverlayNavigator(controller)
                        OverlayHost(overlays, flight = flight) {
                            NavHost(controller, startDestination = ChatsRoute) {
                                composable<ChatsRoute> {
                                    Box(Modifier.fillMaxSize()) {
                                        Box(
                                            Modifier
                                                .offset(BUBBLE_OFFSET.dp, BUBBLE_OFFSET.dp)
                                                .size(BUBBLE_SIZE.dp)
                                                .mediaOrigin(MESSAGE, RoundedCornerShape(BUBBLE_CORNER.dp)),
                                        ) {
                                            Box(Modifier.fillMaxSize().mediaOriginPicture { bubble })
                                        }
                                    }
                                }
                                overlay<MediaViewerRoute>(
                                    media = {
                                        it.toRoute<MediaViewerRoute>().let { r ->
                                            MediaFlightKey(r.chatId, r.messageId)
                                        }
                                    },
                                ) {
                                    viewer()
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    @Test
    fun `a flight from a bubble to the viewer's page is taken over by the page and ends open`() {
        showOverlay()

        composeRule.runOnUiThread { navController.navigate(MediaViewerRoute(chatId = CHAT, messageId = MESSAGE)) }
        assertEquals(FLOWN_KEY, flight.away)
        assertNotNull(flight.still)
        var frames = 0
        // A frame is drawn only when captured here, and the page takes over in its draw.
        while (flight.phase != MediaFlightPhase.Open && frames < MAX_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            pixels()
            frames++
        }
        assertTrue("not open after $frames frames", frames < MAX_FRAMES)
        composeRule.mainClock.advanceTimeByFrame()
        pixels()

        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertNull("the still flies on after the flight is open", flight.still)
    }

    @Test
    fun `the page has taken over a frame after the first drawn frame of the flight`() {
        showOverlay()

        composeRule.runOnUiThread { navController.navigate(MediaViewerRoute(chatId = CHAT, messageId = MESSAGE)) }
        var frames = 0
        while (flight.still != null && frames < TAKE_OVER_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            pixels()
            frames++
        }

        assertNull("still flying after $frames frames", flight.still)
        assertEquals(MediaFlightPhase.Opening, flight.phase)
    }

    /** The page the follower is told the viewer shows. */
    private var follows by mutableStateOf<Long?>(null)

    /** Whether the follower is composed: it is put in once the flight is open, as the viewer's page is swiped. */
    private var followerOn by mutableStateOf(false)

    private fun openViewer() {
        composeRule.runOnUiThread { navController.navigate(MediaViewerRoute(chatId = CHAT, messageId = MESSAGE)) }
    }

    private fun frame() {
        composeRule.mainClock.advanceTimeByFrame()
        pixels()
    }

    private fun framesUntil(done: () -> Boolean) {
        var frames = 0
        while (!done() && frames < MAX_FRAMES) {
            frame()
            frames++
        }
        assertTrue("not done after $frames frames", frames < MAX_FRAMES)
    }

    private fun showFollower() = showOverlay(viewer = { FlightFollowsPage(follows) })

    @Test
    fun `a flight at rest open follows the page the viewer shows`() {
        showOverlay(viewer = { if (followerOn) FlightFollowsPage(follows) })
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        assertEquals(FLOWN_KEY, flight.away)

        follows = OTHER_MESSAGE
        followerOn = true
        repeat(2) { frame() }

        assertEquals(OTHER_FLOWN_KEY, flight.away)
        follows = MESSAGE
        repeat(2) { frame() }
        assertEquals(FLOWN_KEY, flight.away)
    }

    @Test
    fun `a flight that is still opening keeps the message that is away`() {
        follows = OTHER_MESSAGE
        showFollower()

        openViewer()
        frame()
        frame()

        assertEquals(MediaFlightPhase.Opening, flight.phase)
        assertEquals(FLOWN_KEY, flight.away)
    }

    @Test
    fun `a page shown while the flight was opening is the one away once it rests open`() {
        follows = OTHER_MESSAGE
        showFollower()

        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        frame()

        assertEquals(OTHER_FLOWN_KEY, flight.away)
    }

    @Test
    fun `a flight that is idle keeps what is away`() {
        flight.away = KEY
        composeRule.setContent {
            CompositionLocalProvider(LocalMediaFlight provides flight) { FlightFollowsPage(OTHER_MESSAGE) }
        }
        composeRule.waitForIdle()

        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertEquals(KEY, flight.away)
    }

    @Test
    fun `with nothing away the follower leaves it so`() {
        showFollower()
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        flight.away = null

        follows = OTHER_MESSAGE
        frame()
        frame()

        assertNull(flight.away)
    }

    @Test
    fun `what fades with the flight is drawn at the scrim's alpha over what is behind`() {
        flight.away = KEY
        composeRule.setContent {
            CompositionLocalProvider(LocalMediaFlight provides flight) {
                Box(Modifier.fillMaxSize().background(BACKDROP)) {
                    FadingWithFlight(Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().background(Color.Red)) }
                }
            }
        }
        composeRule.waitForIdle()

        val pixels = pixels()

        assertEquals(0f, flight.fade, 0f)
        assertTrue("the content is drawn at scrim 0", pixels.isBackdropAt(pixels.width / 2, pixels.height / 2))
    }

    @Test
    fun `what fades with the flight is drawn whole once the flight is open`() {
        showOverlay(
            viewer = { FadingWithFlight(Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().background(Color.Red)) } },
        )
        openViewer()
        frame()
        val first = pixels().let { it[it.width / 2, it.height / 2] }
        framesUntil { flight.phase == MediaFlightPhase.Open }
        frame()

        val open = pixels().let { it[it.width / 2, it.height / 2] }

        assertEquals(1f, flight.fade, 0f)
        assertTrue("not the colour once open: $open", maxOf(abs(open.red - 1f), open.green, open.blue) < TOLERANCE)
        assertTrue("already whole in the first frame: $first", first.green > TOLERANCE)
    }

    @Test
    fun `without a flight what fades is drawn as it is`() {
        composeRule.setContent {
            Box(Modifier.fillMaxSize().background(BACKDROP)) {
                FadingWithFlight(Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().background(Color.Red)) }
            }
        }
        composeRule.waitForIdle()

        val pixels = pixels()
        val centre = pixels[pixels.width / 2, pixels.height / 2]

        assertTrue("not the colour: $centre", maxOf(abs(centre.red - 1f), centre.green, centre.blue) < TOLERANCE)
    }

    @Test
    fun `the viewer is landing exactly while its flight is closing`() {
        var landing = false
        showOverlay(viewer = { isFlightLanding().let { SideEffect { landing = it } } })
        val samples = mutableListOf<Triple<MediaFlightPhase, MediaFlightPhase, Boolean>>()
        var before = flight.phase

        fun sample() {
            frame()
            samples += Triple(before, flight.phase, landing)
            before = flight.phase
        }
        openViewer()
        repeat(2) { sample() }
        while (flight.phase != MediaFlightPhase.Open && samples.size < MAX_FRAMES) sample()
        sample()
        composeRule.runOnUiThread { navController.popBackStack() }
        before = flight.phase
        while (flight.phase != MediaFlightPhase.Idle && samples.size < MAX_FRAMES) sample()

        val closing = samples.filter { it.second == MediaFlightPhase.Closing }
        assertTrue("never closed: $samples", closing.isNotEmpty())
        // Composition follows the phase by a frame: what is read in a frame is what the one before wrote.
        samples
            .filter { it.first != MediaFlightPhase.Closing && it.second != MediaFlightPhase.Closing }
            .forEach { assertTrue("landing while ${it.second}: $samples", !it.third) }
        samples
            .filter { it.first == MediaFlightPhase.Closing && it.second == MediaFlightPhase.Closing }
            .forEach { assertTrue("not landing while closing: $samples", it.third) }
        assertTrue(samples.any { it.third })
    }

    private var backs = 0

    /** A viewer that rests open on its flight, whose back is counted in [backs]. */
    private fun restOpen() {
        showOverlay(viewer = { MediaViewerScreen(state = MediaPreviewData.photo, onEvent = {}, onBack = { backs++ }) })
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        frame()
        assertEquals(FLOWN_KEY, flight.away)
    }

    /** Swipes down by [fraction] of the screen's height slowly enough not to be a fling, and holds there. */
    private fun TouchInjectionScope.dragDown(fraction: Float) {
        down(center)
        val steps = DRAG_STEPS
        repeat(steps) { moveBy(Offset(0f, height * fraction / steps), delayMillis = DRAG_STEP_MS) }
    }

    @Test
    fun `a swipe down on a flown viewer writes the finger's hold to the flight as it moves`() {
        restOpen()
        assertEquals(MediaFlightHold.None, flight.hold)

        composeRule.onRoot().performTouchInput { dragDown(SHORT_DRAG) }
        frame()

        val first = flight.hold
        assertTrue("the offset did not follow the drag: $first", first.offset.y > 0f)
        assertTrue("the scrim did not fade: $first", first.scrim < 1f && flight.scrim < 1f)
        assertEquals(1f, first.scale, 0f)
        composeRule.onRoot().performTouchInput { moveBy(Offset(0f, 2 * viewConfiguration.touchSlop)) }
        frame()
        assertTrue("the hold did not move on: ${flight.hold}", flight.hold.offset.y > first.offset.y)
        assertTrue("the scrim rose: ${flight.hold}", flight.hold.scrim < first.scrim)
        assertEquals(flight.hold.scrim, flight.fade, 0.0001f)
    }

    @Test
    fun `a short swipe springs the hold back to none and keeps the viewer open`() {
        restOpen()
        composeRule.onRoot().performTouchInput {
            dragDown(SHORT_DRAG)
            advanceEventTime(RELEASE_WAIT_MS)
            up()
        }
        frame()
        assertTrue("never held: ${flight.hold}", flight.hold.offset.y > 0f || flight.hold.moves)

        framesUntil { flight.hold == MediaFlightHold.None }

        assertEquals(0, backs)
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertEquals(FLOWN_KEY, flight.away)
        assertEquals(1f, flight.scrim, 0f)
    }

    @Test
    fun `a swipe past the threshold closes the viewer once and leaves the hold where it was let go`() {
        restOpen()
        composeRule.onRoot().performTouchInput { dragDown(FAR_DRAG) }
        frame()
        val dragged = flight.hold
        assertTrue("not far enough: $dragged", dragged.scrim < 1f)
        composeRule.onRoot().performTouchInput {
            advanceEventTime(RELEASE_WAIT_MS)
            up()
        }
        repeat(2) { frame() }

        assertEquals(1, backs)
        assertEquals(dragged.offset.y, flight.hold.offset.y, 0.5f)
        assertEquals(dragged.scale, flight.hold.scale, 0f)
        assertEquals(dragged.scrim, flight.hold.scrim, 0.0001f)
        repeat(SETTLE_FRAMES) { frame() }
        assertEquals(1, backs)
        assertEquals(dragged.offset.y, flight.hold.offset.y, 0.5f)
    }

    private companion object {
        const val SHORT_DRAG = 0.08f
        const val FAR_DRAG = 0.4f
        const val DRAG_STEPS = 4
        const val DRAG_STEP_MS = 200L
        const val RELEASE_WAIT_MS = 500L
        const val SETTLE_FRAMES = 10
        const val PAGE_SIZE = 100
        const val HALF = 0.5f
        const val FROM = 20f
        const val FADE_FRAMES = 3
        val VIDEO_KEY = MediaFlightKey(0L, 2L)

        /** The first drawn frame finds the page ready; the next one has the hand-over. */
        const val TAKE_OVER_FRAMES = 2
        const val MESSAGE = 1L
        const val OTHER_MESSAGE = 2L
        const val CHAT = 3L
        val KEY = MediaFlightKey(0L, MESSAGE)
        val FLOWN_KEY = MediaFlightKey(CHAT, MESSAGE)
        val OTHER_FLOWN_KEY = MediaFlightKey(CHAT, OTHER_MESSAGE)

        // Between the top bar and the photo, which is as wide as the screen.
        const val ABOVE_PHOTO = 5
        const val TOLERANCE = 0.02f
        const val PICTURE_SIZE = 16
        const val BUBBLE_OFFSET = 24
        const val BUBBLE_SIZE = 120
        const val BUBBLE_CORNER = 12
        const val MAX_FRAMES = 300
        val BACKDROP = Color.Magenta
    }
}
