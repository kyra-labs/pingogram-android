package dev.kyralabs.pingogram.core.ui.navigation

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.kyralabs.pingogram.core.testing.WholeSlices
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlightChat
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.mediaOrigin
import dev.kyralabs.pingogram.core.ui.transition.mediaOriginPicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The way in of an overlay its media's flight carries in: there is none. It is shown in full from its first
 * composition and waits for nothing, while an overlay without a flight still starts hidden.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class OverlayCarriedEnterTest {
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
    private lateinit var navController: NavHostController

    /** The content's transition as it first composed: its current and its target state. */
    private var firstStates: Pair<EnterExitState, EnterExitState>? = null
    private var placed = false

    private fun show(
        carried: Boolean = true,
        content: @Composable () -> Unit = { GreenContent() },
    ) {
        val bubble =
            ImageBitmap(PICTURE_SIZE, PICTURE_SIZE).also {
                val paint = Paint().apply { color = Color.Red }
                Canvas(it).drawRect(0f, 0f, PICTURE_SIZE.toFloat(), PICTURE_SIZE.toFloat(), paint)
            }
        composeRule.setContent {
            CompositionLocalProvider(
                LocalMediaFlightChat provides CHAT,
                LocalOverlaySlices provides WholeSlices,
            ) {
                PingogramTheme(dynamicColor = false) {
                    val controller = rememberNavController().also { navController = it }
                    val overlays = rememberOverlayNavigator(controller)
                    OverlayHost(overlays, flight = flight) {
                        NavHost(controller, startDestination = BELOW) {
                            composable(BELOW) { Bubble(bubble) }
                            addDestination(destination(overlays, carried, content))
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun destination(
        overlays: OverlayNavigator,
        carried: Boolean,
        content: @Composable () -> Unit,
    ): OverlayNavigator.Destination {
        val overlayContent: @Composable AnimatedVisibilityScope.() -> Unit = {
            if (firstStates == null) firstStates = transition.currentState to transition.targetState
            content()
        }
        return OverlayNavigator
            .Destination(
                navigator = overlays,
                media = if (carried) ({ MediaFlightKey(CHAT, MESSAGE) }) else null,
                content = { overlayContent() },
            ).apply { route = OVERLAY }
    }

    @Composable
    private fun Bubble(picture: ImageBitmap) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .offset(BUBBLE_OFFSET.dp, BUBBLE_OFFSET.dp)
                    .size(BUBBLE_SIZE.dp)
                    .mediaOrigin(MESSAGE, RoundedCornerShape(BUBBLE_CORNER.dp)),
            ) {
                Box(Modifier.fillMaxSize().mediaOriginPicture { picture })
            }
        }
    }

    @Composable
    private fun GreenContent() {
        Box(Modifier.fillMaxSize().onPlaced { placed = true }.drawBehind { drawRect(FILL) })
    }

    private fun open() {
        composeRule.runOnUiThread { navController.navigate(OVERLAY) }
    }

    private fun pixels(): PixelMap = composeRule.onRoot().captureToImage().toPixelMap()

    /** Steps one frame and captures it, so that it is drawn. */
    private fun frame(): PixelMap {
        composeRule.mainClock.advanceTimeByFrame()
        return pixels()
    }

    /** Opens the overlay and checks that its content is first placed in [PLACED_FRAME], drawn whole in it. */
    private fun assertDrawnWholeAsPlaced() {
        open()
        repeat(PLACED_FRAME - 1) {
            frame()
            assertTrue("placed before frame $PLACED_FRAME", !placed)
        }
        val pixels = frame()

        assertTrue("not placed in frame $PLACED_FRAME", placed)
        // The bottom right corner, far from the bubble and its media.
        val actual = pixels[pixels.width - CORNER_INSET, pixels.height - CORNER_INSET]
        assertEquals(FILL.red, actual.red, TOLERANCE)
        assertEquals(FILL.green, actual.green, TOLERANCE)
        assertEquals(FILL.blue, actual.blue, TOLERANCE)
    }

    @Test
    fun `an overlay its media's flight carries in is shown in full from its first composition`() {
        show()
        assertNull(firstStates)

        open()
        frame()

        assertNotNull(firstStates)
        assertEquals(EnterExitState.Visible to EnterExitState.Visible, firstStates)
    }

    @Test
    fun `a carried overlay is drawn whole in the frame it is placed, with no fade of its own`() {
        show()

        assertDrawnWholeAsPlaced()
    }

    @Test
    fun `a carried overlay comes in on the same frame whatever its content holds back`() {
        show {
            PostponeOverlayEnter(ready = false)
            GreenContent()
        }

        assertDrawnWholeAsPlaced()
    }

    @Test
    fun `an overlay without a flight still comes in hidden`() {
        show(carried = false)

        open()
        frame()

        assertEquals(EnterExitState.PreEnter, firstStates?.first)
        assertEquals(EnterExitState.PreEnter, firstStates?.second)
    }

    private companion object {
        const val BELOW = "below"
        const val OVERLAY = "overlay"
        const val MESSAGE = 1L
        const val CHAT = 3L
        const val PICTURE_SIZE = 16
        const val BUBBLE_OFFSET = 24
        const val BUBBLE_SIZE = 120
        const val BUBBLE_CORNER = 12
        const val CORNER_INSET = 10
        const val TOLERANCE = 0.02f

        /** Composed in the first frame, measured ahead in the second, placed in the third. */
        const val PLACED_FRAME = 3
        val FILL = Color.Green
    }
}
