package dev.kyralabs.pingogram.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.ui.navigation.CoverBelow
import dev.kyralabs.pingogram.core.ui.navigation.OverlayHost
import dev.kyralabs.pingogram.core.ui.navigation.overlay
import dev.kyralabs.pingogram.core.ui.navigation.rememberOverlayNavigator
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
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
 * The screen below an opaque overlay on a host with a flight (`docs/adr/0053-media-viewer-flight.md`, decision 4):
 * under an overlay that its media's flight carried in, it stays placed and is drawn at alpha 0, so its way back
 * uncovers it with nothing laid out or recorded again; under any other overlay, or without a flight, it is not
 * placed as ever.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class OverlayFlightBelowTest {
    @get:Rule(order = 0)
    val activityRegistration = ActivityRegistration(ComponentActivity::class.java)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val flight = MediaFlight()
    private lateinit var navController: NavHostController

    /** Changed to lay the screen below out again; [placements] counts the times it was placed. */
    private var tick by mutableIntStateOf(0)
    private var placements = 0

    /** How often the screen below recorded its drawing. */
    private var draws = 0

    /** The screen below: a probe of its placement, a drawing that counts, and a bubble for [MESSAGE]. */
    @Composable
    private fun BelowScreen(
        picture: ImageBitmap,
        bubbleOwnLayer: Boolean,
    ) {
        Box(
            Modifier.fillMaxSize().layout { measurable, constraints ->
                tick
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    placements++
                    placeable.place(0, 0)
                }
            },
        ) {
            Box(
                Modifier.fillMaxSize().drawBehind {
                    draws++
                    drawRect(BELOW_COLOUR)
                },
            )
            Box(
                Modifier
                    .size(BUBBLE_SIZE.dp)
                    .then(if (bubbleOwnLayer) Modifier.graphicsLayer {} else Modifier)
                    .mediaOrigin(MESSAGE, RoundedCornerShape(CORNER.dp))
                    .background(Color.Green),
            ) {
                Box(Modifier.fillMaxSize().mediaOriginPicture { picture })
            }
        }
    }

    private fun setContent(
        withMedia: Boolean = true,
        withFlight: Boolean = true,
        bubbleOwnLayer: Boolean = true,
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
                            composable<Screen> {
                                BelowScreen(picture, bubbleOwnLayer)
                            }
                            overlay<Picture>(
                                media =
                                    if (withMedia) {
                                        { entry ->
                                            entry.toRoute<Picture>().let { MediaFlightKey(it.chatId, it.messageId) }
                                        }
                                    } else {
                                        null
                                    },
                            ) { entry ->
                                CoverBelow { true }
                                Box(Modifier.fillMaxSize().testTag(OVERLAY)) {
                                    Box(
                                        Modifier
                                            .align(Alignment.Center)
                                            .size(PAGE_WIDTH.dp, PAGE_HEIGHT.dp)
                                            .mediaFlightPage(entry.toRoute<Picture>().messageId)
                                            .background(PAGE_COLOUR),
                                    ) {
                                        Box(Modifier.size(1.dp).mediaFlightPagePicture { true })
                                    }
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

    private fun open(messageId: Long = MESSAGE) =
        composeRule.runOnUiThread { navController.navigate(Picture(chatId = CHAT, messageId = messageId)) }

    private fun pop() = composeRule.runOnUiThread { navController.popBackStack() }

    private fun frame() = composeRule.mainClock.advanceTimeByFrame()

    /** One frame on, drawn for real. */
    private fun capture(): PixelMap {
        frame()
        return composeRule.onRoot().captureToImage().toPixelMap()
    }

    private fun framesUntil(
        each: () -> Unit = {},
        until: () -> Boolean,
    ) {
        var count = 0
        while (!until() && count < MAX_FRAMES) {
            each()
            count++
        }
        assertTrue("not done after $count frames", count < MAX_FRAMES)
    }

    /** Opens a carried overlay and steps until it rests open and shown in full. */
    private fun openSettled(messageId: Long = MESSAGE) {
        open(messageId)
        framesUntil({ capture() }) { flight.phase == MediaFlightPhase.Open }
        repeat(SETTLE) { capture() }
    }

    /** Opens an overlay nothing carried in and lets it fade in to full. */
    private fun openFading() {
        open(OTHER_MESSAGE)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        repeat(SETTLE) { capture() }
    }

    /** Whether the screen below is placed now: whether laying it out again reaches its placement. */
    private fun belowPlaced(): Boolean {
        val before = placements
        composeRule.runOnIdle { tick++ }
        // Applies the write: a block run on idle first waits for what was written before it.
        composeRule.runOnIdle {}
        repeat(2) { frame() }
        return placements > before
    }

    @Test
    fun `under a carried overlay shown in full the screen below is still placed`() {
        setContent()
        openSettled()

        assertTrue("the flight did not carry the overlay in", flight.away == MediaFlightKey(CHAT, MESSAGE))
        assertTrue(belowPlaced())
    }

    @Test
    fun `under an overlay that nothing carried in the screen below is not placed, and is again once it pops`() {
        setContent()
        openFading()

        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertTrue("placed under a covering overlay", !belowPlaced())

        pop()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false

        assertTrue("not placed after the overlay went", belowPlaced())
    }

    @Test
    fun `under an overlay registered without media the screen below is not placed`() {
        setContent(withMedia = false)
        openFading()

        assertTrue("placed under a covering overlay", !belowPlaced())
    }

    @Test
    fun `without a flight on the host an overlay shown in full leaves the screen below not placed`() {
        setContent(withFlight = false)
        openFading()

        assertTrue("placed under a covering overlay", !belowPlaced())
    }

    @Test
    fun `popping a carried overlay does not record the screen below again`() {
        setContent()
        openSettled()
        val drawnOpen = draws
        assertTrue("never drawn", drawnOpen > 0)

        pop()
        framesUntil({ capture() }) { flight.phase == MediaFlightPhase.Idle }
        repeat(AFTER) { capture() }

        assertEquals("the screen below recorded its drawing again", drawnOpen, draws)
    }

    @Test
    fun `nothing of the screen below shows under a carried overlay shown in full`() {
        setContent()
        openSettled()

        val image = composeRule.onRoot().captureToImage().toPixelMap()

        assertNotNear(image[image.width - EDGE, EDGE], BELOW_COLOUR)
        assertNear(image[image.width / 2, image.height / 2], PAGE_COLOUR)
    }

    @Test
    fun `while a carried overlay closes the screen below shows outside the media under the scrim`() {
        setContent()
        openSettled()
        pop()
        var closing = 0

        framesUntil({
            val image = capture()
            if (flight.phase == MediaFlightPhase.Closing) {
                closing++
                val keep = 1f - flight.scrim
                val corner = image[image.width - EDGE, EDGE]
                assertNear(corner, Color(BELOW_COLOUR.red * keep, BELOW_COLOUR.green * keep, BELOW_COLOUR.blue * keep))
            }
        }) { flight.phase == MediaFlightPhase.Idle && closing > 0 }

        assertTrue("no closing frame", closing > 0)
    }

    private fun assertNear(
        actual: Color,
        expected: Color,
    ) = assertTrue("$actual is not near $expected", actual.distance(expected) <= TOLERANCE)

    private fun assertNotNear(
        actual: Color,
        unexpected: Color,
    ) = assertTrue("$actual is near $unexpected", actual.distance(unexpected) > TOLERANCE)

    private fun Color.distance(other: Color) =
        maxOf(
            abs(red - other.red),
            abs(green - other.green),
            abs(blue - other.blue),
        )

    private companion object {
        val PAGE_COLOUR = Color.Yellow
        val BELOW_COLOUR = Color.Blue
        const val OVERLAY = "viewer-page"
        const val MESSAGE = 7L
        const val CHAT = 1L
        const val OTHER_MESSAGE = 8L
        const val BUBBLE_SIZE = 80
        const val CORNER = 12
        const val PAGE_WIDTH = 200
        const val PAGE_HEIGHT = 300
        const val PICTURE_SIZE = 16
        const val MAX_FRAMES = 300
        const val SETTLE = 12
        const val AFTER = 2
        const val EDGE = 10
        const val TOLERANCE = 0.03f
    }
}
