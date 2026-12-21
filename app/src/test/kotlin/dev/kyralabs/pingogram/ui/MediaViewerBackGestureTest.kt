package dev.kyralabs.pingogram.ui

import androidx.activity.BackEventCompat
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasContentDescriptionExactly
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.MainActivityUiState
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers
import dev.kyralabs.pingogram.core.navigation.ChatsRoute
import dev.kyralabs.pingogram.core.navigation.MediaViewerRoute
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightHold
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.di.DispatchersModule
import dev.kyralabs.pingogram.feature.media.navigation.navigateToMediaViewer
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerUiState
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerViewModel
import dev.kyralabs.pingogram.ui.ChatsScript.ADA
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.drinkless.tdlib.TdApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.lang.management.ManagementFactory
import java.time.LocalTime
import kotlin.reflect.KClass
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.feature.chat.R as ChatR
import dev.kyralabs.pingogram.feature.media.R as MediaR

/**
 * A predictive back gesture on a viewer whose photo a flight carries, frame by frame on the test clock: the gesture
 * writes the finger's hold to the flight in its frame and composes nothing in the conversation, a cancelled one
 * returns the hold to none with the viewer open, and a completed one closes the flight from the scale it left at.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class, DispatchersModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = COMPACT)
class MediaViewerBackGestureTest : MediaViewerTransitionScaffold() {
    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @BindValue
    @JvmField
    @field:Dispatcher(PingogramDispatchers.Default)
    val defaultDispatcher: CoroutineDispatcher = Dispatchers.Main

    @BindValue
    @JvmField
    @field:Dispatcher(PingogramDispatchers.IO)
    val ioDispatcher: CoroutineDispatcher = Dispatchers.Main

    @BindValue
    @JvmField
    @field:ApplicationScope
    val boundApplicationScope: CoroutineScope = applicationScope

    @Test
    fun `a back gesture from the left edge holds the flown photo in its frame and moves it aside to the right`() {
        val flight = MediaFlight()
        showFlownViewer(flight)
        counter.start()
        counter.reset()

        backGesture(BackEventCompat.EDGE_LEFT, GESTURE_PROGRESS)
        val frame = frames(1).single()

        val hold = flight.hold
        assertEquals(predictiveBackScale(GESTURE_PROGRESS), hold.scale, 0.0001f)
        assertTrue("not smaller: $hold", hold.scale < 1f)
        assertTrue("not moved to the right: $hold", hold.offset.x > 0f)
        assertTrue("the scrim did not fade: $hold", hold.scrim < 1f)
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertTrue(navController.currentDestination?.hasRoute<MediaViewerRoute>() == true)
        composeRule.onNode(viewerPage).assertExists()
        val items = listOf(frame).composed().filter { it.isConversationItem() || MESSAGE_LIST in it }
        assertEquals("the conversation composed for the gesture", emptyList<String>(), items)
    }

    @Test
    fun `a back gesture from the right edge moves the flown photo aside to the left`() {
        val flight = MediaFlight()
        showFlownViewer(flight)

        backGesture(BackEventCompat.EDGE_RIGHT, GESTURE_PROGRESS)
        frames(1)

        assertTrue("not smaller: ${flight.hold}", flight.hold.scale < 1f)
        assertTrue("not moved to the left: ${flight.hold}", flight.hold.offset.x < 0f)
        assertTrue(navController.currentDestination?.hasRoute<MediaViewerRoute>() == true)
    }

    @Test
    fun `the frames of a back gesture compose nothing in the conversation as the hold follows the finger`() {
        val flight = MediaFlight()
        showFlownViewer(flight)
        counter.start()
        counter.reset()
        val dispatcher = composeRule.activity.onBackPressedDispatcher
        composeRule.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
        }
        val scales = mutableListOf<Float>()
        val recorded = mutableListOf<FrameRecord>()

        listOf(0.2f, 0.5f, 0.8f).forEach { progress ->
            composeRule.runOnUiThread {
                dispatcher.dispatchOnBackProgressed(
                    BackEventCompat(progress * GESTURE_SWIPE, 0f, progress, BackEventCompat.EDGE_LEFT),
                )
            }
            recorded += frames(1)
            scales += flight.hold.scale
        }

        assertEquals("the hold did not shrink with the gesture: $scales", scales.sortedDescending(), scales)
        assertEquals(3, scales.distinct().size)
        val items = recorded.composed().filter { it.isConversationItem() || MESSAGE_LIST in it }
        assertEquals("the conversation composed during the gesture", emptyList<String>(), items)
    }

    @Test
    fun `a cancelled back gesture returns the hold to none and keeps the viewer open`() {
        val flight = MediaFlight()
        showFlownViewer(flight)
        backGesture(BackEventCompat.EDGE_LEFT, GESTURE_PROGRESS)
        frames(1)
        assertTrue("never held: ${flight.hold}", flight.hold.moves)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        var settled = 0
        while (flight.hold != MediaFlightHold.None && settled < CLOSE_FRAMES) {
            frames(1)
            settled++
        }

        assertTrue("the hold did not settle within $CLOSE_FRAMES frames: ${flight.hold}", settled < CLOSE_FRAMES)
        assertEquals(MediaFlightHold.None, flight.hold)
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertEquals(MediaFlightKey(ADA, PHOTO_MESSAGE), flight.away)
        assertEquals(1f, flight.scrim, 0f)
        assertTrue(navController.currentDestination?.hasRoute<MediaViewerRoute>() == true)
        composeRule.onNode(viewerPage).assertExists()
    }

    @Test
    fun `a completed back gesture closes the flight in the same frame from the scale it was let go at`() {
        val flight = MediaFlight()
        showFlownViewer(flight)
        backGesture(BackEventCompat.EDGE_LEFT, GESTURE_PROGRESS)
        frames(1)
        val held = flight.hold
        assertTrue("never held: $held", held.moves)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        frames(1)

        assertEquals(MediaFlightPhase.Closing, flight.phase)
        assertEquals(held.scale, flight.hold.scale, 0f)
        assertTrue(navController.currentDestination?.hasRoute<ChatsRoute>() == true)
        assertEquals(0, composeRule.onAllNodes(viewerPage).fetchSemanticsNodes().size)
        flightFrames(flight, mutableListOf(), until = { flight.phase == MediaFlightPhase.Idle }, limit = CLOSE_FRAMES)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertNull(flight.away)
        assertEquals(MediaFlightHold.None, flight.hold)
    }

    @Test
    fun `the conversation takes a tap one frame after a back gesture completes`() {
        val flight = MediaFlight()
        showFlownViewer(flight)
        backGesture(BackEventCompat.EDGE_LEFT, GESTURE_PROGRESS)
        frames(1)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNode(hasContentDescription(string(ChatR.string.chat_back))).performClick()
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNode(adaRow).assertExists()
    }

    /** Starts a back gesture from [edge] and takes it to [progress]. */
    private fun backGesture(
        edge: Int,
        progress: Float,
    ) {
        val dispatcher = composeRule.activity.onBackPressedDispatcher
        composeRule.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, edge))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(progress * GESTURE_SWIPE, 0f, progress, edge))
        }
    }

    private companion object {
        /** How far a back gesture has gone, and how many pixels of swipe that is. */
        const val GESTURE_PROGRESS = 0.6f
        const val GESTURE_SWIPE = 200f
    }
}

private const val COMPACT = "w411dp-h891dp-xxhdpi"
