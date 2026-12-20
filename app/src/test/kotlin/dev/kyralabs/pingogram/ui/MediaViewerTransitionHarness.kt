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
 * What the media viewer's transition tests share: the app's shell on a [FakeTdlibClient] with the chats of
 * [ChatsScript], its dispatchers on the main looper as the test clock is, the test clock's frames with what each
 * composed ([RecompositionCounter]), and the steps that open a photo from its bubble into the viewer.
 */
abstract class MediaViewerTransitionHarness {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    protected val counter = RecompositionCounter()

    /**
     * An older photo of Ada's, just before the photo the viewer opens on: its neighbour in the viewer and in the
     * conversation. None unless a test sets it.
     */
    protected var neighbour: TdApi.Message? = null

    /** A photo TDLib knows (GetMessage) that the conversation's history does not show: no bubble on screen. */
    protected var offscreen: TdApi.Message? = null

    /** Holds TDLib's answer to the viewer's searches (its neighbouring pages) until completed; none unless set. */
    protected var searchAnswered: CompletableDeferred<Unit>? = null

    /**
     * Ada's history, newest first: a photo, then its [neighbour] if any, then texts, enough to fill the screen under
     * the viewer.
     */
    protected val history: List<TdApi.Message>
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

    protected fun photo(id: Long) =
        TdApiFixtures.message(
            id = id,
            chatId = ADA,
            sender = TdApi.MessageSenderUser(ADA),
            content = TdApiFixtures.messagePhoto(),
        )

    protected val tdlib =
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

    /**
     * The scope the app's work runs in, on the main looper as the test clock does: the view models' and repositories'
     * hops (`flowOn`, `withContext`) come back through the looper in the order they were posted, not at a real-time
     * moment that a loaded machine moves into another frame. `Main`, not `Main.immediate`: a hop still takes a looper
     * turn, as `Dispatchers.Default` takes a thread switch, so the frames count as they do on a phone. A test class
     * binds it, with the dispatchers, as `@BindValue` fields: Hilt takes those from a `@HiltAndroidTest` class only.
     */
    protected val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    protected lateinit var navController: NavHostController

    @After
    fun cancelApplicationScope() {
        appScope.cancel()
    }

    /** The conversation with its photo flown to the viewer, resting open. */
    protected fun showFlownViewer(flight: MediaFlight) {
        showConversation(flight)
        composeRule.runOnUiThread { openAction(newestPhotoBubble()).action() }
        flightFrames(flight, mutableListOf(), until = { flight.phase == MediaFlightPhase.Open })
        check(flight.phase == MediaFlightPhase.Open) { "the flight did not open" }
    }

    /** The conversation, opened on Ada's chat with the test clock held, [flight] given to the shell. */
    protected fun showConversation(flight: MediaFlight) {
        setApp(flight)
        awaitNode(adaRow)
        composeRule.onNode(adaRow).performClick()
        awaitPhotoBubble()
        composeRule.mainClock.autoAdvance = false
    }

    /** Steps frames, recording the flight's scrim in [scrims], until [until] holds, for at most [OPEN_FRAMES]. */
    protected fun flightFrames(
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
    protected fun conversationBack(flight: MediaFlight): Boolean =
        navController.currentDestination?.hasRoute<ChatsRoute>() == true &&
            flight.away == null &&
            flight.phase == MediaFlightPhase.Idle

    protected fun bubbleNodes(): Int = composeRule.onAllNodes(photoBubble).fetchSemanticsNodes().size

    /** Lets TDLib answer the searches it held ([searchAnswered]); no frame passes. */
    protected fun answered(answer: CompletableDeferred<Unit>): List<FrameRecord> {
        answer.complete(Unit)
        return emptyList()
    }

    /**
     * How many frames the overlay's transition ran: from the frame it started (its trace composed for the new target)
     * until the frame it settled (composed again), counted over the frames as recorded.
     */
    protected fun List<FrameRecord>.transitionFrames(): Int {
        val traced = tracedFrames()
        return traced[1] - traced[0]
    }

    /** The position in these frames of the one the overlay's transition settled in. */
    protected fun List<FrameRecord>.transitionSettled(): Int = tracedFrames()[1]

    /** The positions in these frames of those the overlay's transition started and settled in. */
    protected fun List<FrameRecord>.tracedFrames(): List<Int> {
        val traced = indices.filter { index -> this[index].recomposed.any { OVERLAY_TRACE in it } }
        check(traced.size >= 2) { "the overlay's transition did not start and settle in these frames" }
        return traced
    }

    /** The photos' nodes in the conversation's bubbles, where they are laid out (on their way, during a transform). */
    protected fun bubblePhotos(): List<Rect> =
        composeRule
            .onAllNodes(hasContentDescriptionExactly(string(UiR.string.preview_photo)), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { it.boundsInRoot }

    /** The bubble of the newest photo, the lowest one on screen. */
    protected fun newestPhotoBubble(): SemanticsNode =
        composeRule.onAllNodes(photoBubble).fetchSemanticsNodes().maxBy { it.boundsInRoot.top }

    protected fun openAction(bubble: SemanticsNode) = customAction(bubble, ChatR.string.content_open)

    protected fun customAction(
        node: SemanticsNode,
        @StringRes label: Int,
    ): CustomAccessibilityAction = node.config[SemanticsActions.CustomActions].single { it.label == string(label) }

    /** The viewer's page [position] of the two photos. */
    protected fun viewerPageOf(position: Int) =
        SemanticsMatcher("is viewer page $position") { node ->
            node.config
                .getOrNull(SemanticsProperties.ContentDescription)
                ?.firstOrNull()
                ?.startsWith("Photo, $position of 2") == true
        }

    /** Whether [page] is the page shown: only that photo's page offers to zoom in. */
    protected fun isShownPage(page: SemanticsMatcher): Boolean =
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
    protected fun List<FrameRecord>.transformFrames(from: Int): List<FrameRecord> =
        drop(from).takeWhile { frame -> frame.recomposed.none { OVERLAY_ENTRY in it } }

    /**
     * One frame of the test clock: what Pingogram's own composables composed again, the main thread's CPU µs, and when
     * it started (the JVM's clock, for a JFR recording's samples).
     */
    protected class FrameRecord(
        val index: Int,
        val cpuMicros: Long,
        val recomposed: List<String>,
        val time: LocalTime,
        val bottomBarShown: Boolean,
    )

    protected fun frames(count: Int): List<FrameRecord> =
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
    protected fun awaitViewerPage() {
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
    protected fun viewerViewModel(): MediaViewerViewModel? {
        val entry =
            navController.currentBackStack.value.lastOrNull { it.destination.hasRoute<MediaViewerRoute>() }
                ?: return null
        return runCatching {
            ViewModelProvider.create(entry.viewModelStore, NoNewViewModels)[MediaViewerViewModel::class]
        }.getOrNull()
    }

    /** Hands out only the view models a store already holds: [ViewModelProvider] asks it only for missing ones. */
    protected object NoNewViewModels : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(
            modelClass: KClass<T>,
            extras: CreationExtras,
        ): T = error("${modelClass.simpleName} is not created yet")
    }

    /** The frames' table, for the review and for placing a JFR recording's samples (the clock is the JVM's). */
    protected fun print(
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

    protected fun List<FrameRecord>.composed(): List<String> =
        flatMap { frame -> frame.recomposed.map { "${frame.index}:$it" } }

    protected fun String.shortName(): String = removePrefix(OWN_PACKAGE)

    /** The composables of the conversation's entries: bubbles and what they show. */
    protected fun String.isConversationItem(): Boolean =
        ITEM_FILES.any { "feature.chat.ui.$it." in this || "feature.chat.ui.content.$it." in this }

    /** The composables of a photo bubble's media, which its shared-element modifier composes again. */
    protected fun String.isSharedMedia(): Boolean = SHARED_MEDIA.any { it in this }

    /** The app on the test clock; with a [flight], the shell's overlay host is given it, as a build with flights is. */
    protected fun setApp(flight: MediaFlight? = null) = composeRule.setContent { App(flight) }

    @Composable
    protected fun App(flight: MediaFlight?) {
        if (flight == null) {
            Shell()
        } else {
            CompositionLocalProvider(LocalMediaFlight provides flight) { Shell() }
        }
    }

    @Composable
    protected fun Shell() {
        PingogramTheme(dynamicColor = false) {
            PingogramApp(
                uiState = MainActivityUiState.SignedIn,
                navController = rememberNavController().also { navController = it },
            )
        }
    }

    protected fun awaitPhotoBubble() {
        awaitUntil("the photo's bubble") { composeRule.onAllNodes(photoBubble).fetchSemanticsNodes().isNotEmpty() }
    }

    protected fun awaitNode(matcher: SemanticsMatcher) {
        awaitUntil(
            "a node of ${matcher.description}",
        ) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    /**
     * Idles the app, then steps the test clock a frame at a time (before it is held) until [condition] holds, for at
     * most [OPEN_FRAMES]: what the app waits for is on the main looper or the test clock, so no wall-clock time passes
     * in the wait.
     */
    protected fun awaitUntil(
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
    protected val photoBubble =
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
    protected val moreButton = hasContentDescription(string(MediaR.string.media_more))

    protected val viewerPage =
        SemanticsMatcher("is a viewer page") { node ->
            node.config
                .getOrNull(SemanticsProperties.ContentDescription)
                ?.firstOrNull()
                ?.startsWith("Photo, ") == true
        }

    protected val adaRow =
        SemanticsMatcher("is Ada's row") { node ->
            node.config
                .getOrNull(SemanticsProperties.ContentDescription)
                ?.firstOrNull()
                ?.startsWith(ADA_TITLE) == true
        } and hasClickAction()

    protected fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)

    protected companion object {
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
