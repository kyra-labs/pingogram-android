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
class MediaViewerTransitionTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    private val counter = RecompositionCounter()

    /**
     * An older photo of Ada's, just before the photo the viewer opens on: its neighbour in the viewer and in the
     * conversation. None unless a test sets it.
     */
    private var neighbour: TdApi.Message? = null

    /** A photo TDLib knows (GetMessage) that the conversation's history does not show: no bubble on screen. */
    private var offscreen: TdApi.Message? = null

    /** Holds TDLib's answer to the viewer's searches (its neighbouring pages) until completed; none unless set. */
    private var searchAnswered: CompletableDeferred<Unit>? = null

    /**
     * Ada's history, newest first: a photo, then its [neighbour] if any, then texts, enough to fill the screen under
     * the viewer.
     */
    private val history: List<TdApi.Message>
        get() =
            listOf(photo(PHOTO_MESSAGE)) + listOfNotNull(neighbour) +
                (1..TEXTS).map { index ->
                    TdApiFixtures.message(
                        id = NEIGHBOUR_MESSAGE - index,
                        chatId = ADA,
                        sender = TdApi.MessageSenderUser(if (index % 3 == 0) ME else ADA),
                        content = TdApiFixtures.messageText("Message $index of the conversation under the viewer"),
                        isOutgoing = index % 3 == 0,
                    )
                }

    private fun photo(id: Long) =
        TdApiFixtures.message(
            id = id,
            chatId = ADA,
            sender = TdApi.MessageSenderUser(ADA),
            content = TdApiFixtures.messagePhoto(),
        )

    private val tdlib =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready).also { tdlib ->
            ChatsScript.install(tdlib)
            tdlib.on(TdApi.GetChatHistory::class) { request ->
                val messages =
                    if (request.chatId == ADA && request.fromMessageId == 0L) history.toTypedArray() else emptyArray()
                TdResult.Success(TdApi.Messages(messages.size, messages))
            }
            tdlib.on(TdApi.GetMessage::class) { request ->
                (
                    history +
                        listOfNotNull(
                            offscreen,
                        )
                ).firstOrNull { it.id == request.messageId }?.let { TdResult.Success(it) }
                    ?: TdResult.Failure(TdError(NOT_FOUND, "Not Found"))
            }
            tdlib.on(TdApi.SearchChatMessages::class) {
                searchAnswered?.await()
                val photos = (listOf(history.first()) + listOfNotNull(neighbour)).toTypedArray()
                TdResult.Success(TdApi.FoundChatMessages(photos.size, photos, 0))
            }
            tdlib.on(TdApi.GetMessageProperties::class) {
                TdResult.Success(
                    TdApi.MessageProperties().apply {
                        canBeForwarded = true
                        canBeSaved = true
                    },
                )
            }
        }

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    /**
     * The app's dispatchers and scope all run on the main looper, as the test clock does: the view models' and
     * repositories' hops (`flowOn`, `withContext`) come back through the looper in the order they were posted, not at
     * a real-time moment that a loaded machine moves into another frame. `Main`, not `Main.immediate`: a hop still
     * takes a looper turn, as `Dispatchers.Default` takes a thread switch, so the frames count as they do on a phone.
     */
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
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var navController: NavHostController

    @After
    fun cancelApplicationScope() {
        applicationScope.cancel()
    }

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

    /** The conversation with its photo flown to the viewer, resting open. */
    private fun showFlownViewer(flight: MediaFlight) {
        showConversation(flight)
        composeRule.runOnUiThread { openAction(newestPhotoBubble()).action() }
        flightFrames(flight, mutableListOf(), until = { flight.phase == MediaFlightPhase.Open })
        check(flight.phase == MediaFlightPhase.Open) { "the flight did not open" }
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

    /** The conversation, opened on Ada's chat with the test clock held, [flight] given to the shell. */
    private fun showConversation(flight: MediaFlight) {
        setApp(flight)
        awaitNode(adaRow)
        composeRule.onNode(adaRow).performClick()
        awaitPhotoBubble()
        composeRule.mainClock.autoAdvance = false
    }

    /** Steps frames, recording the flight's scrim in [scrims], until [until] holds, for at most [OPEN_FRAMES]. */
    private fun flightFrames(
        flight: MediaFlight,
        scrims: MutableList<Float>,
        until: () -> Boolean,
        limit: Int = OPEN_FRAMES,
    ) {
        var count = 0
        while (!until() && count < limit) {
            frames(1)
            scrims += flight.scrim
            count++
        }
    }

    /** Whether the conversation is back: on the chat, the flight over, the viewer gone. */
    private fun conversationBack(flight: MediaFlight): Boolean =
        navController.currentDestination?.hasRoute<ChatsRoute>() == true &&
            flight.away == null &&
            flight.phase == MediaFlightPhase.Idle

    private fun bubbleNodes(): Int = composeRule.onAllNodes(photoBubble).fetchSemanticsNodes().size

    /** Lets TDLib answer the searches it held ([searchAnswered]); no frame passes. */
    private fun answered(answer: CompletableDeferred<Unit>): List<FrameRecord> {
        answer.complete(Unit)
        return emptyList()
    }

    /**
     * How many frames the overlay's transition ran: from the frame it started (its trace composed for the new target)
     * until the frame it settled (composed again), counted over the frames as recorded.
     */
    private fun List<FrameRecord>.transitionFrames(): Int {
        val traced = tracedFrames()
        return traced[1] - traced[0]
    }

    /** The position in these frames of the one the overlay's transition settled in. */
    private fun List<FrameRecord>.transitionSettled(): Int = tracedFrames()[1]

    /** The positions in these frames of those the overlay's transition started and settled in. */
    private fun List<FrameRecord>.tracedFrames(): List<Int> {
        val traced = indices.filter { index -> this[index].recomposed.any { OVERLAY_TRACE in it } }
        check(traced.size >= 2) { "the overlay's transition did not start and settle in these frames" }
        return traced
    }

    /** The photos' nodes in the conversation's bubbles, where they are laid out (on their way, during a transform). */
    private fun bubblePhotos(): List<Rect> =
        composeRule
            .onAllNodes(hasContentDescriptionExactly(string(UiR.string.preview_photo)), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { it.boundsInRoot }

    /** The bubble of the newest photo, the lowest one on screen. */
    private fun newestPhotoBubble(): SemanticsNode =
        composeRule.onAllNodes(photoBubble).fetchSemanticsNodes().maxBy { it.boundsInRoot.top }

    private fun openAction(bubble: SemanticsNode) = customAction(bubble, ChatR.string.content_open)

    private fun customAction(
        node: SemanticsNode,
        @StringRes label: Int,
    ): CustomAccessibilityAction = node.config[SemanticsActions.CustomActions].single { it.label == string(label) }

    /** The viewer's page [position] of the two photos. */
    private fun viewerPageOf(position: Int) =
        SemanticsMatcher("is viewer page $position") { node ->
            node.config
                .getOrNull(SemanticsProperties.ContentDescription)
                ?.firstOrNull()
                ?.startsWith("Photo, $position of 2") == true
        }

    /** Whether [page] is the page shown: only that photo's page offers to zoom in. */
    private fun isShownPage(page: SemanticsMatcher): Boolean =
        composeRule.onAllNodes(page).fetchSemanticsNodes().any { node ->
            node.config
                .getOrElseNullable(SemanticsActions.CustomActions) { null }
                .orEmpty()
                .any { it.label == string(MediaR.string.media_zoom_in) }
        }

    /**
     * The frames of the transform: from [from] until the overlay's entry composes again (the transition settled, or the
     * overlay is gone).
     */
    private fun List<FrameRecord>.transformFrames(from: Int): List<FrameRecord> =
        drop(from).takeWhile { frame -> frame.recomposed.none { OVERLAY_ENTRY in it } }

    /**
     * One frame of the test clock: what Pingogram's own composables composed again, the main thread's CPU µs, and when
     * it started (the JVM's clock, for a JFR recording's samples).
     */
    private class FrameRecord(
        val index: Int,
        val cpuMicros: Long,
        val recomposed: List<String>,
        val time: LocalTime,
        val bottomBarShown: Boolean,
    )

    private fun frames(count: Int): List<FrameRecord> =
        (0 until count).map { index ->
            counter.reset()
            val cpu = ManagementFactory.getThreadMXBean()
            val time = LocalTime.now()
            val before = cpu.currentThreadCpuTime
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            val after = cpu.currentThreadCpuTime
            awaitViewerPage()
            val bottomBar = composeRule.onAllNodes(moreButton).fetchSemanticsNodes().isNotEmpty()
            val recomposed = counter.recomposedOwn.map { it.shortName() }
            FrameRecord(index, (after - before) / NANOS_PER_MICRO, recomposed, time, bottomBar)
        }

    /**
     * Lets the main looper run what is due, without advancing the test clock, until the viewer shown has its first
     * page, if it is still loading it. The page comes from TDLib (`ChatMediaRepository.opened`) and the dispatchers
     * of this test run on the main looper, so its continuations are queued there in order and a drain reaches them:
     * after each frame the page has come in, as on a phone, where TDLib answers from memory within a frame. No
     * wall-clock wait: a page still missing after [DRAIN_TURNS] drains is a failure, not a slow machine.
     */
    private fun awaitViewerPage() {
        val viewer = viewerViewModel() ?: return
        var turns = 0
        while (viewer.uiState.value is MediaViewerUiState.Loading &&
            turns++ < DRAIN_TURNS
        ) {
            ShadowLooper.idleMainLooper()
        }
        check(viewer.uiState.value !is MediaViewerUiState.Loading) { "the viewer's first page never came" }
    }

    /** The shown viewer's view model, once its route created it; null before (and without a viewer). */
    private fun viewerViewModel(): MediaViewerViewModel? {
        val entry =
            navController.currentBackStack.value.lastOrNull { it.destination.hasRoute<MediaViewerRoute>() }
                ?: return null
        return runCatching {
            ViewModelProvider.create(entry.viewModelStore, NoNewViewModels)[MediaViewerViewModel::class]
        }.getOrNull()
    }

    /** Hands out only the view models a store already holds: [ViewModelProvider] asks it only for missing ones. */
    private object NoNewViewModels : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(
            modelClass: KClass<T>,
            extras: CreationExtras,
        ): T = error("${modelClass.simpleName} is not created yet")
    }

    /** The frames' table, for the review and for placing a JFR recording's samples (the clock is the JVM's). */
    private fun print(
        phase: String,
        frames: List<FrameRecord>,
    ) {
        println("== $phase: ${frames.size} frames, ${frames.first().time} to ${frames.last().time}")
        println("frame  start         cpu_us  composed")
        frames.forEach { frame ->
            val composed =
                frame.recomposed
                    .groupingBy { it }
                    .eachCount()
                    .entries
                    .joinToString { "${it.key}×${it.value}" }
            val start = frame.time.toString().take(TIME_LENGTH)
            println("%5d  %-12s  %6d  %s".format(frame.index, start, frame.cpuMicros, composed))
        }
    }

    private fun List<FrameRecord>.composed(): List<String> =
        flatMap { frame -> frame.recomposed.map { "${frame.index}:$it" } }

    private fun String.shortName(): String = removePrefix(OWN_PACKAGE)

    /** The composables of the conversation's entries: bubbles and what they show. */
    private fun String.isConversationItem(): Boolean =
        ITEM_FILES.any { "feature.chat.ui.$it." in this || "feature.chat.ui.content.$it." in this }

    /** The composables of a photo bubble's media, which its shared-element modifier composes again. */
    private fun String.isSharedMedia(): Boolean = SHARED_MEDIA.any { it in this }

    /** The app on the test clock; with a [flight], the shell's overlay host is given it, as a build with flights is. */
    private fun setApp(flight: MediaFlight? = null) = composeRule.setContent { App(flight) }

    @Composable
    private fun App(flight: MediaFlight?) {
        if (flight == null) {
            Shell()
        } else {
            CompositionLocalProvider(LocalMediaFlight provides flight) { Shell() }
        }
    }

    @Composable
    private fun Shell() {
        PingogramTheme(dynamicColor = false) {
            PingogramApp(
                uiState = MainActivityUiState.SignedIn,
                navController = rememberNavController().also { navController = it },
            )
        }
    }

    private fun awaitPhotoBubble() {
        awaitUntil("the photo's bubble") { composeRule.onAllNodes(photoBubble).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun awaitNode(matcher: SemanticsMatcher) {
        awaitUntil(
            "a node of ${matcher.description}",
        ) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    /**
     * Idles the app, then steps the test clock a frame at a time (before it is held) until [condition] holds, for at
     * most [OPEN_FRAMES]: what the app waits for is on the main looper or the test clock, so no wall-clock time passes
     * in the wait.
     */
    private fun awaitUntil(
        what: String,
        condition: () -> Boolean,
    ) {
        composeRule.waitForIdle()
        var frames = 0
        while (!condition()) {
            check(frames++ < OPEN_FRAMES) { "$what never came within $OPEN_FRAMES frames" }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
    }

    /** The photo's bubble in the conversation: the one row that offers to open its content. */
    private val photoBubble =
        SemanticsMatcher("has custom action Open") { node ->
            node.config
                .getOrElseNullable(SemanticsActions.CustomActions) { null }
                .orEmpty()
                .any { it.label == string(ChatR.string.content_open) }
        }

    /**
     * The viewer's toolbar's More button: there once its bottom bar composed, which always has it (Forward waits for
     * the message's properties, which may come after the frames this watches).
     */
    private val moreButton = hasContentDescription(string(MediaR.string.media_more))

    private val viewerPage =
        SemanticsMatcher("is a viewer page") { node ->
            node.config
                .getOrNull(SemanticsProperties.ContentDescription)
                ?.firstOrNull()
                ?.startsWith("Photo, ") == true
        }

    private val adaRow =
        SemanticsMatcher("is Ada's row") { node ->
            node.config
                .getOrNull(SemanticsProperties.ContentDescription)
                ?.firstOrNull()
                ?.startsWith(ADA_TITLE) == true
        } and hasClickAction()

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        const val DRAIN_TURNS = 100
        const val ME = 1L
        const val PHOTO_MESSAGE = ADA * 1_000 + 100
        const val NEIGHBOUR_MESSAGE = PHOTO_MESSAGE - 1
        const val OFFSCREEN_MESSAGE = PHOTO_MESSAGE + 5
        const val TEXTS = 30
        const val NOT_FOUND = 404
        const val NANOS_PER_MICRO = 1_000L

        /** Frames of the test clock (16 ms each) for each way: the springs settle well within them. */
        const val OPEN_FRAMES = 60
        const val CLOSE_FRAMES = 60
        const val AFTER_LANDING_FRAMES = 2

        /** Where the conversation is seen under the flight: the left edge, clear of the bars and of the photo. */
        val PROBES = listOf(0.004f to 0.25f, 0.004f to 0.3f, 0.004f to 0.35f)
        const val MIN_LIGHT = 0.1f
        const val PIXEL_TOLERANCE = 0.03f
        const val SETTLED_TAG = "media_viewer_settled"

        /** Frames of a flight within which the viewer's page and controls are there and the flight is Opening. */
        const val FLIGHT_FIRST_FRAMES = 2

        /** Frames after the viewer's or the overlay's composition in which the sides of the transform still compose. */
        const val SETTLE_FRAMES = 4

        /** The frame back waits in while the conversation the viewer hid is placed again (`rememberExitReleased`). */
        const val HELD_FRAMES = 1

        /** A system property with how many times to open and close; 1 unless a profiling run sets it. */
        const val REPEATS_PROPERTY = "pingogram.mediaTransitionRepeats"

        /** The least frames a transform takes on the test clock before its transition settles. */
        const val TRANSFORM_FRAMES = 20

        /**
         * The least frames a whole container transform takes on the test clock: about 49 for its spatial springs. One
         * cut short, its shared bounds dropped on the way, ends with the fades, in about 24.
         */
        const val FULL_TRANSFORM_FRAMES = 40

        /** Frames of the opening before TDLib answers the viewer's searches, once the photo has started growing. */
        const val NEIGHBOUR_FRAMES = 2

        /** Frames into the way out at which the media is on its way back. */
        const val MID_CLOSE_FRAMES = 10

        /** "HH:MM:SS.mmm" of a frame's start. */
        const val TIME_LENGTH = 12

        const val OWN_PACKAGE = "dev.kyralabs.pingogram."
        const val VIEWER_SCREEN = "MediaViewerScreenKt.MediaViewerScreen"
        const val OVERLAY_ENTRY = "OverlayNavigatorKt.OverlayEntry"
        const val OVERLAY_TRACE = "OverlayNavigatorKt.OverlayTransitionTrace"
        const val MESSAGE_LIST = "ChatScreenKt.MessageList"
        const val PAGER = "MediaViewerScreenKt.MediaPager"
        const val PAGE = "MediaPageKt.MediaPage"

        /** What `sharedMediaBounds` composes again in a photo's bubble as a transition starts and ends. */
        val SHARED_MEDIA =
            listOf("MessageContentBodyKt.MediaContent", "MessagePhotoKt.MessagePhoto", "MessagePhotoKt.PhotoImage")

        /** The files whose composables draw the conversation's entries (`feature:chat`'s `ChatRecompositionTest`). */
        val ITEM_FILES =
            listOf(
                "MessageBubbleKt",
                "BubbleFramesKt",
                "BubblePartsKt",
                "BubbleMetaKt",
                "MessageContentBodyKt",
                "MessagePhotoKt",
                "MediaImageKt",
                "ChatPillsKt",
            )
    }
}

/** Frames of the test clock (16 ms each) within which a flight back has ended: 600 ms (ADR 0053's target). */
private const val FLIGHT_BACK_FRAMES = 37

private const val COMPACT = "w411dp-h891dp-xxhdpi"
