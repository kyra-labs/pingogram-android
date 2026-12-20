package dev.kyralabs.pingogram.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.ui.navigation.OverlayHost
import dev.kyralabs.pingogram.core.ui.navigation.overlay
import dev.kyralabs.pingogram.core.ui.navigation.rememberOverlayNavigator
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.mediaFlightPage
import dev.kyralabs.pingogram.core.ui.transition.mediaFlightPagePicture
import dev.kyralabs.pingogram.core.ui.transition.mediaOrigin
import dev.kyralabs.pingogram.core.ui.transition.mediaOriginPicture
import dev.kyralabs.pingogram.ui.ActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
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

    /** The message the overlay's content sets as away once the flight is open; none unless a test sets it. */
    private var movesAwayTo: Long? = null

    private fun setContent(withMedia: Boolean = true) {
        val picture =
            ImageBitmap(PICTURE_SIZE, PICTURE_SIZE).also {
                val paint = Paint().apply { color = Color.Red }
                Canvas(it).drawRect(0f, 0f, PICTURE_SIZE.toFloat(), PICTURE_SIZE.toFloat(), paint)
            }
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val controller = rememberNavController().also { navController = it }
                val overlays = rememberOverlayNavigator(controller)
                OverlayHost(overlays, flight = flight) {
                    NavHost(controller, startDestination = Screen) {
                        composable<Screen> {
                            Box(Modifier.fillMaxSize().testTag(SCREEN)) {
                                Box(
                                    Modifier
                                        .size(BUBBLE_SIZE.dp)
                                        .mediaOrigin(MESSAGE, RoundedCornerShape(CORNER.dp))
                                        .background(Color.Green),
                                ) {
                                    Box(Modifier.fillMaxSize().mediaOriginPicture { picture })
                                }
                            }
                        }
                        overlay<Picture>(
                            media = if (withMedia) ({ entry -> entry.toRoute<Picture>().messageId }) else null,
                        ) { entry ->
                            DisposableEffect(Unit) {
                                composed++
                                onDispose { composed-- }
                            }
                            val phase = flight.phase
                            LaunchedEffect(phase) {
                                val elsewhere = movesAwayTo
                                if (phase == MediaFlightPhase.Open && elsewhere != null) flight.away = elsewhere
                            }
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .testTag(OVERLAY)
                                    .background(PAGE_COLOUR)
                                    .mediaFlightPage(entry.toRoute<Picture>().messageId),
                            ) {
                                Box(Modifier.size(1.dp).mediaFlightPagePicture { true })
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun open(messageId: Long = MESSAGE) =
        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = messageId)) }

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
        assertEquals(MESSAGE, flight.away)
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
        assertEquals(MESSAGE, flight.away)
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

        val image = composeRule.onRoot().captureToImage().toPixelMap()
        val centre = image[image.width / 2, image.height / 2]

        assertNotEquals("the viewer's page is drawn whole in the frame the flight ended", PAGE_COLOUR, centre)
    }

    @Test
    fun `popping a carried overlay whose bubble has gone ends the flight and the entry fades out as any overlay`() {
        movesAwayTo = OTHER_MESSAGE
        setContent()
        open()
        frames { flight.phase == MediaFlightPhase.Open && flight.away == OTHER_MESSAGE }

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

    private companion object {
        val PAGE_COLOUR = Color.Yellow
        const val SCREEN = "screen"
        const val OVERLAY = "viewer-page"
        const val MESSAGE = 7L
        const val OTHER_MESSAGE = 8L
        const val BUBBLE_SIZE = 80
        const val CORNER = 12
        const val PICTURE_SIZE = 16
        const val MAX_FRAMES = 300
    }
}
