package dev.kyralabs.pingogram.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Transition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.ui.navigation.CoverBelow
import dev.kyralabs.pingogram.core.ui.navigation.OVERLAY_ENTER_TIMEOUT_MILLIS
import dev.kyralabs.pingogram.core.ui.navigation.OVERLAY_TEST_TAG
import dev.kyralabs.pingogram.core.ui.navigation.OverlayHost
import dev.kyralabs.pingogram.core.ui.navigation.PostponeOverlayEnter
import dev.kyralabs.pingogram.core.ui.navigation.overlay
import dev.kyralabs.pingogram.core.ui.navigation.rememberOverlayNavigator
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.ui.ActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.core.navigation.ChatsRoute as Screen
import dev.kyralabs.pingogram.core.navigation.MediaViewerRoute as Picture

/**
 * `core:ui`'s overlay destinations (the media viewer's, `OverlayNavigator`): the screen below an overlay stays
 * composed and started while it shows, so coming back composes nothing anew, and is hidden from screen readers
 * meanwhile; the overlay keeps its route's arguments and leaves the back stack with back, and comes in only once its
 * content is ready.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class OverlayNavigatorTest {
    @get:Rule(order = 0)
    val activityRegistration = ActivityRegistration(ComponentActivity::class.java)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navController: NavHostController

    /** How often the screen below was composed from nothing. */
    private var screensCreated = 0

    /** How often the screen below took a tap. */
    private var taps = 0

    /** Whether the overlay's content has what it shows ([PostponeOverlayEnter]). */
    private var ready by mutableStateOf(true)

    /** Whether the overlay covers the screen below completely ([CoverBelow]). */
    private var opaque by mutableStateOf(false)

    /** Changed to make the screen below lay out again, and how often it was placed, and so drawn. */
    private var tick by mutableIntStateOf(0)
    private var belowPlaced = 0

    /** The overlay's way in and out, as its content has it. */
    private var overlayTransition: Transition<EnterExitState>? = null

    /** Whether the endless animations of the screen below stand still ([LocalAnimationsPaused]). */
    private var belowPaused: () -> Boolean = { false }

    private fun setContent() {
        composeRule.setContent {
            val controller = rememberNavController().also { navController = it }
            val overlays = rememberOverlayNavigator(controller)
            OverlayHost(overlays) {
                NavHost(controller, startDestination = Screen) {
                    composable<Screen> {
                        remember { screensCreated++ }
                        belowPaused = LocalAnimationsPaused.current
                        Text(SCREEN, Modifier.clickable { taps++ })
                        Box(
                            Modifier.fillMaxSize().layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) {
                                    tick
                                    belowPlaced++
                                    placeable.place(0, 0)
                                }
                            },
                        )
                    }
                    overlay<Picture> { entry ->
                        overlayTransition = transition
                        PostponeOverlayEnter(ready)
                        CoverBelow { opaque }
                        // Takes every touch, as the media viewer's pager and zoom do.
                        Box(
                            Modifier.fillMaxSize().pointerInput(
                                Unit,
                            ) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
                        ) {
                            Text("$PICTURE ${entry.toRoute<Picture>().messageId}")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `under an opaque overlay shown in full the screen below is not placed, and is again once it shows`() {
        opaque = true
        setContent()
        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 7)) }
        composeRule.waitForIdle()

        val covered = belowPlaced
        tick++
        composeRule.waitForIdle()
        assertEquals("covered", covered, belowPlaced)

        // Dragged away, as the media viewer is: its scrim lets the screen below through again.
        opaque = false
        composeRule.waitForIdle()
        tick++
        composeRule.waitForIdle()
        assertTrue("uncovered", belowPlaced > covered)
    }

    @Test
    fun `back from an overlay that hides the screen below places that screen a frame before the way out starts`() {
        opaque = true
        setContent()
        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 7)) }
        composeRule.waitForIdle()
        val covered = belowPlaced
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { navController.popBackStack() }
        // Lays the screen below out again: placed, it counts.
        tick++
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue("placed", belowPlaced > covered)
        assertEquals("still shown in full", EnterExitState.Visible, overlayTransition?.targetState)

        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
        assertEquals(EnterExitState.PostExit, overlayTransition?.targetState)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("$PICTURE 7").assertDoesNotExist()
        composeRule.onNodeWithText(SCREEN).assertIsDisplayed()
    }

    @Test
    fun `back from an overlay that lets the screen below through starts the way out at once`() {
        setContent()
        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 7)) }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { navController.popBackStack() }
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals(EnterExitState.PostExit, overlayTransition?.targetState)
    }

    @Test
    fun `under an overlay that does not cover it the screen below stays placed`() {
        setContent()
        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 7)) }
        composeRule.waitForIdle()

        val before = belowPlaced
        tick++
        composeRule.waitForIdle()

        assertTrue(belowPlaced > before)
    }

    @Test
    fun `the screen below an overlay stays composed and started, and is not composed again on the way back`() {
        setContent()

        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 7)) }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("$PICTURE 7").assertIsDisplayed()
        val below = navController.getBackStackEntry<Screen>()
        assertEquals(Lifecycle.State.STARTED, below.lifecycle.currentState)
        // Below the overlay, as below a dialog: nothing of it reaches screen readers.
        composeRule.onNodeWithText(SCREEN).assertDoesNotExist()

        composeRule.runOnUiThread { navController.popBackStack() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(SCREEN).assertIsDisplayed()
        composeRule.onNodeWithText("$PICTURE 7").assertDoesNotExist()
        assertEquals(Lifecycle.State.RESUMED, below.lifecycle.currentState)
        assertEquals(1, screensCreated)
    }

    @Test
    fun `the screen below takes a tap in the first frame of an overlay's way out`() {
        setContent()
        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 7)) }
        composeRule.waitForIdle()
        val overlay = navController.currentBackStackEntry!!
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { navController.popBackStack() }
        composeRule.mainClock.advanceTimeByFrame()
        // Still going out, its content still composed and drawn as it fades.
        assertEquals(Lifecycle.State.CREATED, overlay.lifecycle.currentState)

        composeRule.onNodeWithText(SCREEN).performClick()
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals(1, taps)
    }

    @Test
    fun `what animates below an overlay stands still while it is drawn, until its way out ended`() {
        setContent()
        assertFalse("before", belowPaused())

        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 7)) }
        composeRule.waitForIdle()
        assertTrue("shown", belowPaused())
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { navController.popBackStack() }
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue("going out", belowPaused())

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertFalse("gone", belowPaused())
    }

    @Test
    fun `the host is tagged while an overlay is drawn, until its way out ended`() {
        setContent()
        composeRule.onNodeWithTag(OVERLAY_TEST_TAG).assertDoesNotExist()
        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 7)) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OVERLAY_TEST_TAG).assertExists()
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { navController.popBackStack() }
        composeRule.mainClock.advanceTimeByFrame()
        // Its content left the semantics with the way out's first frame; the way out goes on.
        composeRule.onNodeWithText("$PICTURE 7").assertDoesNotExist()
        composeRule.onNodeWithTag(OVERLAY_TEST_TAG).assertExists()

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(OVERLAY_TEST_TAG).assertDoesNotExist()
    }

    @Test
    fun `an overlay is resumed once it came in, and destroyed once it went out`() {
        setContent()

        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 3)) }
        composeRule.waitForIdle()
        val entry = navController.currentBackStackEntry!!
        assertEquals(Lifecycle.State.RESUMED, entry.lifecycle.currentState)

        composeRule.runOnUiThread { navController.popBackStack() }
        composeRule.waitForIdle()

        assertEquals(Lifecycle.State.DESTROYED, entry.lifecycle.currentState)
    }

    @Test
    fun `an overlay waits for its content before it comes in`() {
        ready = false
        setContent()
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 5)) }
        composeRule.mainClock.advanceTimeBy(OVERLAY_ENTER_TIMEOUT_MILLIS / 2)
        val entry = navController.currentBackStackEntry!!
        // Composed but held at the start of its way in.
        composeRule.onNodeWithText("$PICTURE 5").assertExists()
        assertEquals(Lifecycle.State.STARTED, entry.lifecycle.currentState)

        ready = true
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(Lifecycle.State.RESUMED, entry.lifecycle.currentState)
    }

    @Test
    fun `an overlay whose content is never ready comes in after the timeout`() {
        ready = false
        setContent()
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 5)) }
        composeRule.mainClock.advanceTimeBy(OVERLAY_ENTER_TIMEOUT_MILLIS * 3)

        assertEquals(Lifecycle.State.RESUMED, navController.currentBackStackEntry!!.lifecycle.currentState)
    }

    private companion object {
        const val SCREEN = "Conversation"
        const val PICTURE = "Picture"
    }
}
