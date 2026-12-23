package dev.kyralabs.pingogram.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasContentDescriptionExactly
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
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
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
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
import kotlin.math.abs
import kotlin.reflect.KClass
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.feature.chat.R as ChatR
import dev.kyralabs.pingogram.feature.media.R as MediaR

/**
 * What a photo that flies between its bubble and the media viewer composes and draws, frame by frame on the test
 * clock: the viewer's page and controls from the first frame, the conversation live under the scrim and live again
 * as the photo flies back, and the bubble the photo lands on (`docs/adr/0053-media-viewer-flight.md`).
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class, DispatchersModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = COMPACT)
class MediaViewerFlightBackTest : MediaViewerTransitionScaffold() {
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
    fun `opening a photo with a flight places the viewer's page and controls three frames in, composed beside it`() {
        val flight = MediaFlight()
        showConversation(flight)

        composeRule.runOnUiThread { openAction(newestPhotoBubble()).action() }
        val scrims = mutableListOf<Float>()
        val back = hasContentDescription(string(MediaR.string.media_back))
        repeat(VIEWER_PLACED_FRAME) { frame ->
            frames(1)
            scrims += flight.scrim
            if (frame + 1 < VIEWER_PLACED_FRAME) {
                assertFalse("the viewer is placed in frame ${frame + 1}", placed(viewerPage) || placed(back))
            }
            if (frame == 0) {
                composeRule.onNode(viewerPage).assertDoesNotExist()
                composeRule.onNode(back).assertDoesNotExist()
            }
        }
        assertTrue("the page is not placed in frame $VIEWER_PLACED_FRAME", placed(viewerPage))
        assertTrue("the controls are not placed in frame $VIEWER_PLACED_FRAME", placed(back))

        assertEquals(MediaFlightKey(ADA, PHOTO_MESSAGE), flight.away)
        assertEquals(MediaFlightPhase.Opening, flight.phase)
        assertTrue(navController.currentDestination?.hasRoute<MediaViewerRoute>() == true)
        composeRule.onNode(viewerPage).assertExists()
        composeRule.onNode(hasContentDescription(string(MediaR.string.media_back))).assertExists()
        assertEquals("the conversation's bubble is still in the tree", 0, bubbleNodes())
        flightFrames(flight, scrims, until = { flight.phase == MediaFlightPhase.Open })
        assertEquals("the scrim never rose monotonically to one: $scrims", scrims.sorted(), scrims)
        assertEquals(1f, flight.scrim, 0f)
        assertTrue("the flight is not open within $OPEN_FRAMES frames", flight.phase == MediaFlightPhase.Open)
    }

    @Test
    fun `the frames of a flight compose nothing in the conversation`() {
        val flight = MediaFlight()
        showConversation(flight)
        counter.start()
        counter.reset()

        composeRule.runOnUiThread { openAction(newestPhotoBubble()).action() }
        val opening = mutableListOf<FrameRecord>()
        while (flight.phase != MediaFlightPhase.Open && opening.size < OPEN_FRAMES) opening += frames(1)

        val viewerShown = opening.indexOfFirst { it.recomposed.any { name -> VIEWER_SCREEN in name } }
        assertTrue("the viewer's screen never composed: $opening", viewerShown >= 0)
        val after = opening.drop(viewerShown + 1)
        assertTrue("no frames after the viewer composed", after.isNotEmpty())
        val items = after.composed().filter { it.isConversationItem() || MESSAGE_LIST in it }
        assertEquals("the conversation composed during the flight", emptyList<String>(), items)
    }

    @Test
    fun `closing a flown photo gives the conversation back at once`() {
        val flight = MediaFlight()
        showConversation(flight)
        composeRule.runOnUiThread { openAction(newestPhotoBubble()).action() }
        flightFrames(flight, mutableListOf(), until = { flight.phase == MediaFlightPhase.Open })

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        // The back press is handled in the first frame after it: the conversation is the screen from then, with
        // nothing of the viewer over it, and what is left is the photo's way home.
        frames(1)
        assertTrue(navController.currentDestination?.hasRoute<ChatsRoute>() == true)
        assertTrue("the photo's bubble is not in the tree", bubbleNodes() > 0)
        assertEquals(0, composeRule.onAllNodes(viewerPage).fetchSemanticsNodes().size)
        var closed = 1
        while (!conversationBack(flight) && closed < FLIGHT_BACK_FRAMES) {
            frames(1)
            closed++
        }

        assertTrue("the flight did not end within $FLIGHT_BACK_FRAMES frames", conversationBack(flight))
        assertTrue(navController.currentDestination?.hasRoute<ChatsRoute>() == true)
        assertNull(flight.away)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertTrue("the photo's bubble is not in the tree", bubbleNodes() > 0)
        assertEquals(0, composeRule.onAllNodes(viewerPage).fetchSemanticsNodes().size)
    }

    @Test
    fun `closing a flown photo flies it back while the conversation is live from the first frame`() {
        val flight = MediaFlight()
        showFlownViewer(flight)
        composeRule.onRoot().captureToImage()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        frames(1)

        assertEquals(MediaFlightPhase.Closing, flight.phase)
        assertEquals(MediaFlightKey(ADA, PHOTO_MESSAGE), flight.away)
        assertTrue("the photo's bubble is not in the tree", bubbleNodes() > 0)
        assertEquals(0, composeRule.onAllNodes(viewerPage).fetchSemanticsNodes().size)
        assertTrue(navController.currentDestination?.hasRoute<ChatsRoute>() == true)
        val scrims = mutableListOf(flight.scrim)
        flightFrames(flight, scrims, until = { flight.phase == MediaFlightPhase.Idle }, limit = CLOSE_FRAMES)
        assertEquals("the scrim rose while closing: $scrims", scrims.sortedDescending(), scrims)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertNull(flight.away)
        // One frame was stepped before the scrims were recorded, and the first of them is that frame's.
        assertTrue("the flight back took ${scrims.size} frames", scrims.size <= FLIGHT_BACK_FRAMES)
    }

    @Test
    fun `the conversation takes a tap one frame after a flown photo starts closing`() {
        val flight = MediaFlight()
        showFlownViewer(flight)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.mainClock.advanceTimeByFrame()
        // The photo is still on its way back into its bubble; the conversation's back button takes the tap anyway.
        composeRule.onNode(hasContentDescription(string(ChatR.string.chat_back))).performClick()
        composeRule.mainClock.advanceTimeByFrame()

        // The conversation leaves, uncovering the chat list.
        composeRule.onNode(adaRow).assertExists()
    }

    @Test
    fun `the frames of a flight back compose nothing in the conversation`() {
        val flight = MediaFlight()
        showFlownViewer(flight)
        counter.start()
        counter.reset()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        val closing = mutableListOf<FrameRecord>()
        while (flight.phase != MediaFlightPhase.Idle && closing.size < CLOSE_FRAMES) closing += frames(1)
        // For the table only: the frames after the flight ended, in which the overlay's entry may still compose.
        print("closing a flight, then two more frames", closing + frames(AFTER_LANDING_FRAMES))

        assertTrue("the flight did not end within $CLOSE_FRAMES frames", flight.phase == MediaFlightPhase.Idle)
        val inFlight = closing.drop(SETTLE_FRAMES).dropLast(1)
        assertTrue("too few frames of the flight back: ${inFlight.size}", inFlight.size >= TRANSFORM_FRAMES)
        val items = inFlight.composed().filter { it.isConversationItem() || MESSAGE_LIST in it }
        assertEquals("the conversation composed during the flight back", emptyList<String>(), items)
    }

    @Test
    fun `the frames of a flight compose nothing at all once the viewer is placed, nor do those of the flight back`() {
        val flight = MediaFlight()
        showConversation(flight)
        counter.start()
        counter.reset()

        composeRule.runOnUiThread { openAction(newestPhotoBubble()).action() }
        val opening = mutableListOf<FrameRecord>()
        while (flight.phase != MediaFlightPhase.Open && opening.size < OPEN_FRAMES) opening += frames(1)
        assertEquals("the flight did not open\n${table("opening", opening)}", MediaFlightPhase.Open, flight.phase)
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        val closing = mutableListOf<FrameRecord>()
        while (flight.phase != MediaFlightPhase.Idle && closing.size < CLOSE_FRAMES) closing += frames(1)
        assertEquals("the flight did not end\n${table("closing", closing)}", MediaFlightPhase.Idle, flight.phase)

        // The viewer is composed beside the flight's first frames and placed in the third; from then until the frame
        // the media rests in, nothing of the app composes, in either screen.
        val flown = opening.drop(VIEWER_PLACED_FRAME).dropLast(1)
        assertTrue("too few frames of the flight: ${flown.size}", flown.size >= TRANSFORM_FRAMES)
        assertEquals("composed during the flight\n${table("opening", opening)}", emptyList<String>(), flown.composed())
        // Back takes the viewer out of the composition in its first frames; then nothing composes until it lands.
        val back = closing.drop(SETTLE_FRAMES).dropLast(1)
        assertTrue("too few frames of the flight back: ${back.size}", back.size >= TRANSFORM_FRAMES)
        assertEquals(
            "composed during the flight back\n${table("closing", closing)}",
            emptyList<String>(),
            back.composed(),
        )
    }

    @Test
    fun `an older neighbour that comes in while a photo flies neither delays the flight nor composes its page`() {
        neighbour = photo(NEIGHBOUR_MESSAGE)
        // TDLib silent for the whole of a first opening: how long the flight takes by itself.
        searchAnswered = CompletableDeferred()
        val flight = MediaFlight()
        showConversation(flight)
        composeRule.runOnUiThread { openAction(newestPhotoBubble()).action() }
        val alone = pagesByFrame(flight, answerAfter = null)
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        flightFrames(flight, mutableListOf(), until = { conversationBack(flight) }, limit = CLOSE_FRAMES)
        assertTrue("the first viewer did not close", conversationBack(flight))

        // The same opening, with TDLib answering the viewer's searches two frames in, as on a phone: the older
        // photo's page comes in before the opened one.
        val answer = CompletableDeferred<Unit>().also { searchAnswered = it }
        composeRule.runOnUiThread { openAction(newestPhotoBubble()).action() }
        val answered = pagesByFrame(flight, answerAfter = answer)

        assertEquals("the flight took another number of frames: $alone, then $answered", alone.size, answered.size)
        assertEquals(MediaFlightKey(ADA, PHOTO_MESSAGE), flight.away)
        assertTrue("another page was composed before the media rested: $answered", answered.all { it <= 1 })
        // The answer did come: once the media rests, the pager has the neighbour's page beside the opened one's.
        var after = 0
        while (!isShownPage(viewerPageOf(2)) || viewerPages() < 2) {
            check(++after < OPEN_FRAMES) { "the neighbour's page never came: ${viewerPages()} pages" }
            frames(1)
        }
    }

    /**
     * Steps an opening flight to its rest, letting TDLib answer after [NEIGHBOUR_FRAMES] where there is an
     * [answerAfter]: how many of the viewer's pages are composed in each frame.
     */
    private fun pagesByFrame(
        flight: MediaFlight,
        answerAfter: CompletableDeferred<Unit>?,
    ): List<Int> {
        val pages = mutableListOf<Int>()
        while (flight.phase != MediaFlightPhase.Open && pages.size < OPEN_FRAMES) {
            if (pages.size == NEIGHBOUR_FRAMES) answerAfter?.complete(Unit)
            frames(1)
            pages += viewerPages()
        }
        assertEquals("the flight did not open: $pages", MediaFlightPhase.Open, flight.phase)
        return pages
    }

    private fun viewerPages(): Int =
        composeRule.onAllNodes(viewerPage, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun `swiped to its neighbour, a flown viewer lands on the neighbour's bubble`() {
        neighbour = photo(NEIGHBOUR_MESSAGE)
        val flight = MediaFlight()
        setApp(flight)
        awaitNode(adaRow)
        composeRule.onNode(adaRow).performClick()
        awaitUntil("both photos' bubbles") { bubblePhotos().size == 2 }
        val open = openAction(newestPhotoBubble())
        composeRule.runOnUiThread { open.action() }
        composeRule.waitForIdle()
        awaitViewerPage()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        flightFrames(flight, mutableListOf(), until = { flight.phase == MediaFlightPhase.Open })
        assertEquals(MediaFlightKey(ADA, PHOTO_MESSAGE), flight.away)

        val previous =
            customAction(composeRule.onNode(viewerPageOf(2)).fetchSemanticsNode(), MediaR.string.media_show_older)
        composeRule.runOnUiThread { previous.action() }
        var turned = 0
        while (!isShownPage(viewerPageOf(1)) || flight.away != MediaFlightKey(ADA, NEIGHBOUR_MESSAGE)) {
            check(++turned < OPEN_FRAMES) { "the older photo's page never showed, away is ${flight.away}" }
            frames(1)
        }
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        frames(1)

        assertEquals(MediaFlightPhase.Closing, flight.phase)
        assertEquals(MediaFlightKey(ADA, NEIGHBOUR_MESSAGE), flight.away)
        flightFrames(flight, mutableListOf(), until = { flight.phase == MediaFlightPhase.Idle }, limit = CLOSE_FRAMES)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertNull(flight.away)
        assertEquals("both photos' bubbles are in the tree", 2, bubbleNodes())
    }

    @Test
    fun `the conversation stays under the flight's scrim in the first frames of a flight`() {
        val flight = MediaFlight()
        showConversation(flight)
        val conversation = rootPixels()
        val probes = PROBES.map { (x, y) -> Triple(x, y, conversation.pixelAt(x, y)) }
        probes.forEach { (x, y, colour) ->
            assertTrue("the probe ($x, $y) is dark in the conversation itself: $colour", colour.luminance() > MIN_LIGHT)
        }
        assertTrue("the conversation is covered before the tap", flight.coversBelow)

        composeRule.runOnUiThread { openAction(newestPhotoBubble()).action() }
        repeat(FLIGHT_FIRST_FRAMES + 1) { frame ->
            frames(1)
            val pixels = rootPixels()
            assertFalse("covered in frame $frame", flight.coversBelow)
            probes.forEach { (x, y, colour) ->
                val kept = 1f - flight.scrim
                val expected = Color(colour.red * kept, colour.green * kept, colour.blue * kept)
                val actual = pixels.pixelAt(x, y)
                assertTrue(
                    "frame $frame, ($x, $y): $actual, expected the conversation's $colour under a scrim of " +
                        "${flight.scrim}: $expected",
                    actual.near(expected),
                )
            }
        }
        assertEquals(MediaFlightPhase.Opening, flight.phase)

        flightFrames(flight, mutableListOf(), until = { flight.phase == MediaFlightPhase.Open })
        frames(1)

        assertEquals(1f, flight.scrim, 0f)
        assertTrue("the viewer does not cover the conversation once open", flight.coversBelow)
    }

    @Test
    fun `the viewer is not settled in the first frames of a flight and is once the flight is open`() {
        val flight = MediaFlight()
        showConversation(flight)

        composeRule.runOnUiThread { openAction(newestPhotoBubble()).action() }
        repeat(FLIGHT_FIRST_FRAMES) {
            frames(1)
            assertEquals(MediaFlightPhase.Opening, flight.phase)
            composeRule.onNodeWithTag(SETTLED_TAG, useUnmergedTree = true).assertDoesNotExist()
        }
        flightFrames(flight, mutableListOf(), until = { flight.phase == MediaFlightPhase.Open })
        frames(1)

        assertEquals(MediaFlightPhase.Open, flight.phase)
        composeRule.onNodeWithTag(SETTLED_TAG, useUnmergedTree = true).assertExists()
    }

    private fun rootPixels(): PixelMap = composeRule.onRoot().captureToImage().toPixelMap()

    private fun PixelMap.pixelAt(
        x: Float,
        y: Float,
    ): Color = this[(width * x).toInt(), (height * y).toInt()]

    private fun Color.near(other: Color) =
        maxOf(abs(red - other.red), abs(green - other.green), abs(blue - other.blue)) <= PIXEL_TOLERANCE

    @Test
    fun `without a bubble for it the viewer opens with no flight`() {
        offscreen = photo(OFFSCREEN_MESSAGE)
        val flight = MediaFlight()
        showConversation(flight)

        composeRule.runOnUiThread { navController.navigateToMediaViewer(ADA, OFFSCREEN_MESSAGE) }
        frames(FLIGHT_FIRST_FRAMES)

        assertTrue(navController.currentDestination?.hasRoute<MediaViewerRoute>() == true)
        assertNull(flight.away)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        composeRule.onNode(hasContentDescription(string(MediaR.string.media_back))).assertExists()
        assertFalse("a bubble was on screen for it", bubbleNodes() > 0)
    }

    private companion object {
        /** Where the conversation is seen under the flight: the left edge, clear of the bars and of the photo. */
        val PROBES = listOf(0.004f to 0.25f, 0.004f to 0.3f, 0.004f to 0.35f)

        /** Frames into an opening after which TDLib answers the viewer's searches. */
        const val NEIGHBOUR_FRAMES = 2

        const val MIN_LIGHT = 0.1f

        const val PIXEL_TOLERANCE = 0.03f

        const val SETTLED_TAG = "media_viewer_settled"

        /** The viewer exists, unplaced, from frame 2 of a flight, is measured ahead then, and is placed in frame 3. */
        const val VIEWER_PLACED_FRAME = 3

        /** Frames at the start of a flight that other tests step through: it is Opening, the viewer not yet placed. */
        const val FLIGHT_FIRST_FRAMES = 2
    }
}

/** Frames of the test clock (16 ms each) within which a flight back has ended: 600 ms (ADR 0053's target). */
private const val FLIGHT_BACK_FRAMES = 37

private const val COMPACT = "w411dp-h891dp-xxhdpi"
