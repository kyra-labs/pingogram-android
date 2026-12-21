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
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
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
 * What is below an overlay that hides it (`docs/adr/0053-media-viewer-flight.md`): its bubbles are a flight's ends
 * while the screen is placed, which it is under the overlay the flight carried in and not under another, and it is
 * drawn in every frame of a flight until the viewer is open under a full scrim.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class OverlayFlightBelowFramesTest : OverlayFlightScaffold() {
    @Test
    fun `under an open opaque flown viewer the bubble is an origin and the screen below draws nothing`() {
        setContent(covering = true, smallPage = true, seeBelow = true)
        val live = checkNotNull(flight.origin(KEY)).picture
        assertTrue("the screen below is not drawn before the viewer", belowDrawn())

        open()
        frames { flight.phase == MediaFlightPhase.Open && flight.scrim >= 1f }
        frame()

        assertTrue(flight.coversBelow)
        assertEquals("the bubble's bounds are not its live bounds", live, flight.origin(KEY)?.picture)
        assertNotNull(flight.originPicture(KEY))
        assertFalse("the screen below is drawn under the opaque viewer", belowDrawn())
        popAndSettle()
        assertEquals(live, flight.origin(KEY)?.picture)
        assertTrue("the screen below is not drawn after the viewer left", belowDrawn())
    }

    @Test
    fun `under an opaque overlay for a message without a bubble no bubble is an origin until the overlay leaves`() {
        setContent(covering = true, smallPage = true, seeBelow = true)
        assertNotNull(flight.origin(KEY))

        open(messageId = OTHER_MESSAGE)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        frame()

        assertEquals(MediaFlightPhase.Idle, flight.phase)
        composeRule.onNodeWithTag(OVERLAY).assertExists()
        assertNull(flight.origin(KEY))
        assertNull(flight.originPicture(KEY))
        assertFalse("the screen below is drawn under the opaque overlay", belowDrawn())

        pop()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        frame()

        composeRule.onNodeWithTag(OVERLAY).assertDoesNotExist()
        assertNotNull(flight.origin(KEY))
        assertTrue("the screen below is not drawn after the overlay left", belowDrawn())
    }

    @Test
    fun `under an opaque overlay registered without media no bubble is an origin until the overlay leaves`() {
        setContent(withMedia = false, covering = true, smallPage = true, seeBelow = true)

        open()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        frame()

        composeRule.onNodeWithTag(OVERLAY).assertExists()
        assertNull(flight.origin(KEY))
        assertNull(flight.originPicture(KEY))
        assertFalse("the screen below is drawn under the opaque overlay", belowDrawn())

        pop()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        frame()

        composeRule.onNodeWithTag(OVERLAY).assertDoesNotExist()
        assertNotNull(flight.origin(KEY))
    }

    @Test
    fun `the screen below is drawn in every frame of an opening until the flight is open under a full scrim`() {
        setContent(covering = true, smallPage = true, seeBelow = true)
        assertTrue(belowDrawn())
        val seen = mutableListOf<String>()

        open()
        var settled = 0
        while (settled < SETTLED_FRAMES && seen.size < MAX_FRAMES) {
            frame()
            val covers = flight.phase == MediaFlightPhase.Open && flight.scrim >= 1f
            val drawn = belowDrawn()
            seen += "${flight.phase} scrim ${flight.scrim} drawn $drawn"
            assertEquals("frame ${seen.size}: ${seen.last()}", !covers, drawn)
            if (covers) settled++
        }

        assertTrue("never open under a full scrim: $seen", settled == SETTLED_FRAMES)
        assertTrue("never drawn while opening: $seen", seen.first().endsWith("drawn true"))
    }

    @Test
    fun `from the first frame of a closing the screen below is drawn again and never blank in between`() {
        setContent(covering = true, smallPage = true, seeBelow = true)
        open()
        frames { flight.phase == MediaFlightPhase.Open && flight.scrim >= 1f }
        frame()
        assertFalse("the screen below is drawn under the opaque viewer", belowDrawn())

        pop()
        val seen = mutableListOf<String>()
        do {
            frame()
            val drawn = belowDrawn()
            seen += "${flight.phase} scrim ${flight.scrim} drawn $drawn"
            assertTrue("frame ${seen.size}: the screen below is blank: ${seen.last()}", drawn)
        } while (flight.phase != MediaFlightPhase.Idle && seen.size < MAX_FRAMES)

        assertEquals("the first frame of the way back was not a closing: $seen", "Closing", seen.first().take(7))
    }
}
