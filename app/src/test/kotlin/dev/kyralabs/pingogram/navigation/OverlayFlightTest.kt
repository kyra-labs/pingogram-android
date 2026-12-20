package dev.kyralabs.pingogram.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
import org.junit.Assert.assertNotNull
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

    private var mediaCalls = 0

    private fun setContent(
        withMedia: Boolean = true,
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
                                if (covering) CoverBelow { flight.coversBelow }
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .testTag(OVERLAY)
                                        .mediaFlightPage(entry.toRoute<Picture>().messageId),
                                ) {
                                    Box(Modifier.size(1.dp).mediaFlightPagePicture { true })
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
        const val SCREEN = "screen"
        const val OVERLAY = "viewer-page"
        const val MESSAGE = 7L
        const val CHAT = 1L
        const val OTHER_CHAT = 2L
        val KEY = MediaFlightKey(CHAT, MESSAGE)
        const val OTHER_MESSAGE = 8L
        const val BUBBLE_SIZE = 80
        const val CORNER = 12
        const val PICTURE_SIZE = 16
        const val MAX_FRAMES = 300
    }
}
