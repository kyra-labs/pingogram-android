package dev.kyralabs.pingogram.core.ui.navigation

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ShouldPauseCallback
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
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.mediaOrigin
import dev.kyralabs.pingogram.core.ui.transition.mediaOriginPicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * System back while an overlay carried in by its media's flight is still being composed in slices: its content's own
 * back handler is not in the tree yet, so the overlay takes back itself and leaves, its media flying back to its
 * bubble, and the screen below hears nothing. Once the content is composed, back is the content's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class OverlayCarriedBackTest {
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

    /** While true the overlay's content composes nothing more: every slice stops at once. */
    private var held = true
    private var belowBacks = 0
    private var contentBacks = 0
    private var contentComposed = false

    private fun show(carried: Boolean = true) {
        val bubble = ImageBitmap(PICTURE_SIZE, PICTURE_SIZE)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalMediaFlightChat provides CHAT,
                LocalOverlaySlices provides OverlaySlices { ShouldPauseCallback { held } },
            ) {
                PingogramTheme(dynamicColor = false) {
                    val controller = rememberNavController().also { navController = it }
                    val overlays = rememberOverlayNavigator(controller)
                    OverlayHost(overlays, flight = flight) {
                        NavHost(controller, startDestination = BELOW) {
                            composable(BELOW) { Below(bubble) }
                            addDestination(destination(overlays, carried))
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
    ) = OverlayNavigator
        .Destination(
            navigator = overlays,
            media = if (carried) ({ MediaFlightKey(CHAT, MESSAGE) }) else null,
            content = {
                contentComposed = true
                BackHandler { contentBacks++ }
                Box(Modifier.fillMaxSize())
            },
        ).apply { route = OVERLAY }

    /** The screen below, which takes back as the conversation over the chat list does. */
    @Composable
    private fun Below(picture: ImageBitmap) {
        BackHandler { belowBacks++ }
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

    private fun open() {
        composeRule.runOnUiThread { navController.navigate(OVERLAY) }
    }

    private fun back() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
    }

    private fun frames(count: Int) = repeat(count) { composeRule.mainClock.advanceTimeByFrame() }

    private fun route(): String? = composeRule.runOnUiThread<String?> { navController.currentDestination?.route }

    @Test
    fun `back before the carried overlay's content is composed closes the overlay, not the screen below`() {
        show()
        open()
        frames(2)
        assertFalse("the content was composed although its slices are held", contentComposed)

        back()
        frames(1)

        assertEquals(0, belowBacks)
        assertEquals(BELOW, route())
    }

    @Test
    fun `the overlay closed that way sends its media back to its bubble and is gone when it has landed`() {
        show()
        open()
        frames(2)
        assertEquals(MediaFlightPhase.Opening, flight.phase)

        back()
        frames(2)
        assertEquals(MediaFlightPhase.Closing, flight.phase)

        composeRule.mainClock.advanceTimeBy(LANDED_MILLIS)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertFalse("the content was composed after the overlay left", contentComposed)
        assertEquals(0, belowBacks)
    }

    @Test
    fun `back in the first frame after the tap closes the overlay too`() {
        show()
        open()
        frames(1)

        back()
        frames(1)

        assertEquals(0, belowBacks)
        assertEquals(BELOW, route())
    }

    @Test
    fun `back once the content is composed is the content's own`() {
        show()
        open()
        frames(2)
        held = false
        frames(PLACED_FRAMES)
        assertTrue("the content was not composed", contentComposed)

        back()
        frames(1)

        assertEquals(1, contentBacks)
        assertEquals(0, belowBacks)
        assertEquals(OVERLAY, route())
    }

    @Test
    fun `back as soon as the content is applied is the content's own, before it is placed`() {
        show()
        open()
        frames(2)
        held = false
        frames(1)
        assertTrue("the content was not composed", contentComposed)

        back()
        frames(1)

        assertEquals(1, contentBacks)
        assertEquals(OVERLAY, route())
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

        /** Composed in one frame, measured ahead in the next, placed in the third; one more to settle. */
        const val PLACED_FRAMES = 4
        const val LANDED_MILLIS = 2_000L
    }
}
