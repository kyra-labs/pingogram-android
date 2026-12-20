package dev.kyralabs.pingogram.ui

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
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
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
 * What composes, frame by frame on the test clock, while a photo opens from a conversation into the media viewer and
 * closes back into its bubble (`docs/PERFORMANCE.md` §4, §9: the container transform runs in the layout and draw
 * phases, so a frame of it composes nothing; the conversation below the overlay composes nothing either way).
 * Counted with [RecompositionCounter] over the whole shell ([PingogramApp]), the chats of [ChatsScript] on a
 * [FakeTdlibClient], as `MediaViewerNavigationTest` runs them. The main thread's CPU time per frame goes with each
 * frame, so a frame that composes the viewer stands out from the frames of the transform; the table is printed for
 * `docs/audit/performance-review-2026-11.md` and for a JFR recording of the test (`-Ppingogram.jfr`, §9), whose
 * samples the printed times place.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class, DispatchersModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = COMPACT)
class MediaViewerTransitionTest : MediaViewerTransitionHarness() {
    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    // The app's dispatchers and scope all run on the main looper ([appScope]).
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
    val applicationScope: CoroutineScope = appScope

    @Test
    fun `opening and closing a photo composes nothing per frame of the transform`() {
        setApp()
        awaitNode(adaRow)
        composeRule.onNode(adaRow).performClick()
        awaitPhotoBubble()
        val open =
            composeRule
                .onNode(photoBubble)
                .fetchSemanticsNode()
                .config[SemanticsActions.CustomActions]
                .single { it.label == string(ChatR.string.content_open) }
        composeRule.mainClock.autoAdvance = false
        counter.start()
        counter.reset()

        // For a JFR recording, more openings and closings give more samples (REPEATS_PROPERTY); the last one counts.
        var opening = emptyList<FrameRecord>()
        var closing = emptyList<FrameRecord>()
        repeat(System.getProperty(REPEATS_PROPERTY)?.toIntOrNull() ?: 1) {
            composeRule.runOnUiThread { open.action() }
            opening = frames(OPEN_FRAMES)
            assertTrue(navController.currentDestination?.hasRoute<MediaViewerRoute>() == true)
            composeRule.onNode(viewerPage).assertExists()

            composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
            closing = frames(CLOSE_FRAMES)
            assertTrue(navController.currentDestination?.hasRoute<ChatsRoute>() == true)
            composeRule.onAllNodes(viewerPage).fetchSemanticsNodes().let { assertEquals(0, it.size) }
            print("opening", opening)
            print("closing", closing)
        }

        // The first frames of the opening compose the viewer (its view model, its page, its chrome), then the overlay's
        // entry as its transition starts and the shared media's own composables (the bubble's content, the title's
        // avatar: their shared-element modifiers read whether a transition is active); the frames of the transform
        // after that compose nothing, in either screen, until the entry composes again as the transition settles.
        val viewerShown = opening.indexOfFirst { it.recomposed.any { name -> VIEWER_SCREEN in name } }
        assertTrue("the viewer's screen never composed: $opening", viewerShown >= 0)
        // The bottom bar (caption, toolbar and its tooltips) composes once the way in has settled, not with the pages
        // in the frames before the transform starts (docs/audit/performance-review-2026-11.md, M2).
        val bottomBar = opening.indexOfFirst { it.bottomBarShown }
        assertTrue("the bottom bar never showed", bottomBar >= 0)
        assertTrue("the bottom bar composed before the way in settled: $bottomBar", bottomBar > TRANSFORM_FRAMES)
        val transformIn = opening.transformFrames(from = viewerShown + SETTLE_FRAMES)
        assertTrue("too few frames of the transform in: ${transformIn.size}", transformIn.size >= TRANSFORM_FRAMES)
        assertEquals("composed in the frames of the transform in", emptyList<String>(), transformIn.composed())
        // Closing composes the overlay's host, the entry and the shared media's own composables in its first frames,
        // then nothing until the viewer is gone, when the overlay leaves the composition. Its way out starts a frame
        // later than the way in, after the frame that places the conversation again (HELD_FRAMES).
        val transformOut = closing.transformFrames(from = SETTLE_FRAMES + HELD_FRAMES)
        assertTrue("too few frames of the transform out: ${transformOut.size}", transformOut.size >= TRANSFORM_FRAMES)
        assertEquals("composed in the frames of the transform out", emptyList<String>(), transformOut.composed())
        // No bubble row composes either way: only the shared media's own content, in the photo's bubble, and never the
        // list.
        val items = (opening + closing).flatMap { it.recomposed }.filter { it.isConversationItem() }
        assertEquals("bubble rows composed", emptyList<String>(), items.filter { "MessageBubbleKt" in it })
        assertEquals("content of other bubbles composed", emptyList<String>(), items.filterNot { it.isSharedMedia() })
        val lists = (opening + closing).flatMap { it.recomposed }.filter { MESSAGE_LIST in it }
        assertEquals("the list composed", emptyList<String>(), lists)
    }

    @Test
    fun `a photo whose older neighbour comes in while it opens still grows out of its bubble at full length`() {
        neighbour = photo(NEIGHBOUR_MESSAGE)
        val answer = CompletableDeferred<Unit>().also { searchAnswered = it }
        setApp()
        awaitNode(adaRow)
        composeRule.onNode(adaRow).performClick()
        awaitPhotoBubble()
        val open = openAction(newestPhotoBubble())
        composeRule.mainClock.autoAdvance = false
        counter.start()
        counter.reset()

        composeRule.runOnUiThread { open.action() }
        // The neighbour comes from TDLib once the photo has started growing, as on a phone, where TDLib answers the
        // viewer's searches a few milliseconds after the viewer composed: a page comes in before the opened one.
        val opening = frames(NEIGHBOUR_FRAMES) + answered(answer) + frames(OPEN_FRAMES)
        print("opening", opening)

        val transform = opening.transitionFrames()
        assertTrue("the way in was cut short: $transform frames", transform >= FULL_TRANSFORM_FRAMES)
        // Until the way in has settled the pager holds the opened photo alone: the neighbour's coming composes neither
        // the pager nor a page again in the frames of the transform (ADR 0052, PR 1).
        val pages =
            opening
                .subList(NEIGHBOUR_FRAMES, opening.transitionSettled())
                .composed()
                .filter { PAGER in it || PAGE in it }
        assertEquals("the pages composed before the way in settled", emptyList<String>(), pages)
    }

    @Test
    fun `swiped to its neighbour, the viewer closes into the neighbour's bubble at full length`() {
        neighbour = photo(NEIGHBOUR_MESSAGE)
        setApp()
        awaitNode(adaRow)
        composeRule.onNode(adaRow).performClick()
        awaitUntil("both photos' bubbles") { bubblePhotos().size == 2 }
        val open = openAction(newestPhotoBubble())
        composeRule.runOnUiThread { open.action() }
        composeRule.waitForIdle()
        awaitViewerPage()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false

        // Previous turns to the older photo; back goes in the first frame its page is the one shown (it offers to zoom
        // in), so the way out takes its media at once.
        val previous =
            customAction(composeRule.onNode(viewerPageOf(2)).fetchSemanticsNode(), MediaR.string.media_show_older)
        composeRule.runOnUiThread { previous.action() }
        var turned = 0
        while (!isShownPage(viewerPageOf(1))) {
            check(++turned < OPEN_FRAMES) { "the older photo's page never showed" }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        counter.start()
        counter.reset()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        val early = frames(MID_CLOSE_FRAMES)
        val moving = bubblePhotos()
        val closing = early + frames(CLOSE_FRAMES)
        print("closing", closing)
        val rest = bubblePhotos()

        // The neighbour's media moves on its way back into its bubble; the opened photo's bubble stays where it is. The
        // nodes come in the conversation's order both times; the opened photo, the newest, is the lowest at rest.
        val newest = rest.indices.maxBy { rest[it].top }
        val older = rest.indices.single { it != newest }
        assertEquals("the opened photo's bubble moved", rest[newest], moving[newest])
        assertTrue(
            "the neighbour's media was not on its way: ${moving[older]}, at rest ${rest[older]}",
            moving[older] != rest[older],
        )
        val transform = closing.transitionFrames()
        assertTrue("the way out was cut short: $transform frames", transform >= FULL_TRANSFORM_FRAMES)
    }

    @Test
    fun `the conversation takes a tap one frame after closing starts`() {
        setApp()
        awaitNode(adaRow)
        composeRule.onNode(adaRow).performClick()
        awaitPhotoBubble()
        val open =
            composeRule
                .onNode(photoBubble)
                .fetchSemanticsNode()
                .config[SemanticsActions.CustomActions]
                .single { it.label == string(ChatR.string.content_open) }
        composeRule.runOnUiThread { open.action() }
        composeRule.waitForIdle()
        awaitViewerPage()
        composeRule.waitForIdle()
        composeRule.onNode(viewerPage).assertExists()
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.mainClock.advanceTimeByFrame()
        // The photo is still on its way back into its bubble; the conversation's back button takes the tap anyway.
        composeRule.onNode(hasContentDescription(string(ChatR.string.chat_back))).performClick()
        composeRule.mainClock.advanceTimeByFrame()

        // The conversation leaves, uncovering the chat list.
        composeRule.onNode(adaRow).assertExists()
    }

    @Test
    fun `opening a photo with a flight shows the viewer's page and controls from the first frames`() {
        val flight = MediaFlight()
        showConversation(flight)

        composeRule.runOnUiThread { openAction(newestPhotoBubble()).action() }
        val scrims = mutableListOf<Float>()
        repeat(FLIGHT_FIRST_FRAMES) {
            frames(1)
            scrims += flight.scrim
        }

        assertEquals(PHOTO_MESSAGE, flight.away)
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
        var closed = 0
        while (!conversationBack(flight) && closed < CLOSE_FRAMES) {
            frames(1)
            closed++
        }

        assertTrue("the conversation did not come back within $CLOSE_FRAMES frames", closed < CLOSE_FRAMES)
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

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        frames(1)

        assertEquals(MediaFlightPhase.Closing, flight.phase)
        assertEquals(PHOTO_MESSAGE, flight.away)
        assertTrue("the photo's bubble is not in the tree", bubbleNodes() > 0)
        assertEquals(0, composeRule.onAllNodes(viewerPage).fetchSemanticsNodes().size)
        assertTrue(navController.currentDestination?.hasRoute<ChatsRoute>() == true)
        val scrims = mutableListOf(flight.scrim)
        flightFrames(flight, scrims, until = { flight.phase == MediaFlightPhase.Idle }, limit = CLOSE_FRAMES)
        assertEquals("the scrim rose while closing: $scrims", scrims.sortedDescending(), scrims)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertNull(flight.away)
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
        assertEquals(PHOTO_MESSAGE, flight.away)

        val previous =
            customAction(composeRule.onNode(viewerPageOf(2)).fetchSemanticsNode(), MediaR.string.media_show_older)
        composeRule.runOnUiThread { previous.action() }
        var turned = 0
        while (!isShownPage(viewerPageOf(1)) || flight.away != NEIGHBOUR_MESSAGE) {
            check(++turned < OPEN_FRAMES) { "the older photo's page never showed, away is ${flight.away}" }
            frames(1)
        }
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        frames(1)

        assertEquals(MediaFlightPhase.Closing, flight.phase)
        assertEquals(NEIGHBOUR_MESSAGE, flight.away)
        flightFrames(flight, mutableListOf(), until = { flight.phase == MediaFlightPhase.Idle }, limit = CLOSE_FRAMES)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertNull(flight.away)
        assertEquals("both photos' bubbles are in the tree", 2, bubbleNodes())
    }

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
}

private const val COMPACT = "w411dp-h891dp-xxhdpi"
