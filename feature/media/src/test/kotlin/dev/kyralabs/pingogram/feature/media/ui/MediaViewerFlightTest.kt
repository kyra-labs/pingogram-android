package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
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
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.mediaOrigin
import dev.kyralabs.pingogram.core.ui.transition.mediaOriginPicture
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import dev.kyralabs.pingogram.feature.media.ui.preview.PreviewImages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * The viewer's side of a media's flight (`docs/adr/0053-media-viewer-flight.md`): the screen draws no scrim of its own
 * while a media is away, and the page, fitted in the viewer, is where the flight ends and takes it over.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class MediaViewerFlightTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val flight = MediaFlight()
    private lateinit var navController: NavHostController

    private fun showScreen() {
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalMediaFlight provides flight) {
                PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                    PreviewImages {
                        Box(Modifier.fillMaxSize().background(BACKDROP)) {
                            MediaViewerScreen(state = MediaPreviewData.photo, onEvent = {}, onBack = {})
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
        flight.away = MESSAGE
        showScreen()

        val pixels = pixels()

        assertTrue("scrim drawn above the photo", pixels.isBackdropAt(pixels.width / 2, pixels.height / ABOVE_PHOTO))
    }

    @Test
    fun `the scrim is back once the media is no longer away`() {
        flight.away = MESSAGE
        showScreen()

        flight.away = null
        composeRule.waitForIdle()

        assertTrue("scrim missing", !pixels().isBackdropAt(pixels().width / 2, pixels().height / ABOVE_PHOTO))
    }

    private fun showOverlay() {
        val bubble =
            ImageBitmap(PICTURE_SIZE, PICTURE_SIZE).also {
                val paint = Paint().apply { color = Color.Red }
                Canvas(it).drawRect(0f, 0f, PICTURE_SIZE.toFloat(), PICTURE_SIZE.toFloat(), paint)
            }
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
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
                                overlay<MediaViewerRoute>(media = { it.toRoute<MediaViewerRoute>().messageId }) {
                                    MediaViewerScreen(state = MediaPreviewData.photo, onEvent = {}, onBack = {})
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

        composeRule.runOnUiThread { navController.navigate(MediaViewerRoute(chatId = 1, messageId = MESSAGE)) }
        assertEquals(MESSAGE, flight.away)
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
    fun `the page has taken over in the first drawn frame of the flight`() {
        showOverlay()

        composeRule.runOnUiThread { navController.navigate(MediaViewerRoute(chatId = 1, messageId = MESSAGE)) }
        var frames = 0
        while (flight.still != null && frames < TAKE_OVER_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            pixels()
            frames++
        }

        assertNull("still flying after $frames frames", flight.still)
        assertEquals(MediaFlightPhase.Opening, flight.phase)
    }

    private companion object {
        const val TAKE_OVER_FRAMES = 1
        const val MESSAGE = 1L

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
