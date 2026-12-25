package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.IntSize
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.rules.ActivityScenarioRule
import dev.kyralabs.pingogram.core.ui.theme.SharedAxisDistance
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackPopEnter
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackPopExit
import dev.kyralabs.pingogram.core.ui.theme.sharedAxisXEnter
import dev.kyralabs.pingogram.core.ui.theme.sharedAxisXExit
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.core.ui.transition.ProvideSharedTransitionScope
import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import dev.kyralabs.pingogram.feature.chats.navigation.GlobalSearchState
import dev.kyralabs.pingogram.feature.chats.navigation.HeaderPage
import dev.kyralabs.pingogram.feature.chats.navigation.headerPageTransform
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData

/** A [button] of the Chats header as one frame draws it. */
internal data class ButtonFrame(
    /** The button's own size, without its touch height; null while the chat list is not on screen. */
    val size: IntSize?,
    val position: Offset,
    /** Its page is on screen, coming, going or there. */
    val pageShows: Boolean,
)

/**
 * The Chats tab with every header button that opens a page, and those pages, in a `NavHost` with the app's transitions
 * and shared bounds (`PingogramNavHost`), on the test's clock; [frame] by [frame], what a button's size is.
 */
internal class HeaderButtonScaffold(
    private val rule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
) {
    private lateinit var navController: NavHostController

    /** Shows the chat list and lets it settle; from then on the test plays the clock. */
    fun show(
        variant: ScreenshotVariant = ScreenshotVariant.Light,
        inked: Boolean = false,
    ) {
        rule.setContent {
            ScreenshotTheme(variant) {
                if (inked) Inked { Destinations() } else Destinations()
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    /** The size of a page, which fills the window. */
    val window: IntSize get() = rule.onRoot().fetchSemanticsNode().size

    fun button(page: HeaderPage): SemanticsNodeInteraction = rule.onNodeWithContentDescription(page.spoken)

    fun scrollTo(page: HeaderPage) {
        // Catch-up's button is in the status line, which does not scroll.
        if (page == HeaderPage.CatchUp) return
        rule.mainClock.autoAdvance = true
        button(page).performScrollTo()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    /** [page]'s button drawn at rest, with nothing on its way. */
    fun atRest(page: HeaderPage): IntSize = checkNotNull(read(page).size)

    /** Taps [page]'s button and plays its page's way in, to the end or for so many [frames]. */
    fun open(
        page: HeaderPage,
        frames: Int? = null,
    ): List<ButtonFrame> {
        button(page).performClick()
        return if (frames == null) play(page) else List(frames) { frame(page) }
    }

    /** Goes back as the page's back arrow does, and plays its way out to the end, each frame to [onFrame]. */
    fun close(
        page: HeaderPage,
        onFrame: (ButtonFrame) -> Unit = {},
    ): List<ButtonFrame> {
        rule.runOnUiThread { navController.popBackStack() }
        return play(page, onFrame)
    }

    /** A back gesture over [page], held as far as [reached], frame by frame. */
    fun startGesture(
        page: HeaderPage,
        reached: Float,
    ): List<ButtonFrame> {
        val dispatcher = rule.activity.onBackPressedDispatcher
        rule.runOnUiThread { dispatcher.dispatchOnBackStarted(backEvent(0f)) }
        // The finger is down before it moves, and then moves from frame to frame.
        return (0..GESTURE_FRAMES).map { step ->
            rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(backEvent(reached * step / GESTURE_FRAMES)) }
            frame(page)
        }
    }

    fun finishGesture(page: HeaderPage): List<ButtonFrame> {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        return play(page)
    }

    fun cancelGesture(page: HeaderPage): List<ButtonFrame> {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        return play(page)
    }

    /** The frames until only one of the chat list and [page] is left, as the transition is over, and a few more. */
    fun play(
        page: HeaderPage,
        onFrame: (ButtonFrame) -> Unit = {},
    ): List<ButtonFrame> {
        val frames = mutableListOf<ButtonFrame>()
        do {
            frames += frame(page).also(onFrame)
            check(frames.size < TOO_MANY_FRAMES) { "The transition never ended" }
        } while (frames.size < FRAMES_AFTER || frames.takeLast(FRAMES_AFTER).any { it.pageShows && it.size != null })
        return frames
    }

    /** One more frame, and [page]'s button in it. */
    fun frame(page: HeaderPage): ButtonFrame {
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
        return read(page)
    }

    private fun read(page: HeaderPage): ButtonFrame {
        val node = rule.onAllNodesWithContentDescription(page.spoken).fetchSemanticsNodes().singleOrNull()
        // The innermost of its modifiers have the size Material's surface paints, inside the touch height.
        val painted =
            node
                ?.layoutInfo
                ?.getModifierInfo()
                ?.last()
                ?.coordinates
        return ButtonFrame(
            size = painted?.size,
            position = painted?.positionInRoot() ?: Offset.Unspecified,
            pageShows = rule.onAllNodesWithTag(page.name).fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Composable
    private fun Destinations() {
        val controller = rememberNavController().also { navController = it }
        val motion = MaterialTheme.motionScheme
        val distance = with(LocalDensity.current) { SharedAxisDistance.roundToPx() }
        SharedTransitionLayout {
            ProvideSharedTransitionScope(this) {
                NavHost(
                    navController = controller,
                    startDestination = CHATS,
                    enterTransition = { sharedAxisXEnter(motion, distance, forward = true) },
                    exitTransition = { sharedAxisXExit(motion, distance, forward = true) },
                    popEnterTransition = { sharedAxisXEnter(motion, distance, forward = false) },
                    popExitTransition = { sharedAxisXExit(motion, distance, forward = false) },
                    predictivePopEnterTransition = { predictiveBackPopEnter() },
                    predictivePopExitTransition = { predictiveBackPopExit(motion) },
                ) {
                    composable(CHATS) { ProvideNavAnimatedVisibilityScope(this) { Chats() } }
                    HeaderPage.entries.forEach { page ->
                        composable(page.name) { ProvideNavAnimatedVisibilityScope(this) { Page(page) } }
                    }
                }
            }
        }
    }

    @Composable
    private fun Chats() {
        CompositionLocalProvider(
            LocalHeaderDownloads provides { HeaderDownloads.Running(files = 3, progress = null) },
            LocalChatSwipes provides ChatSwipes(),
        ) {
            ChatListScreen(
                state = ChatListPreviewData.content,
                onEvent = {},
                summary = { SUMMARY },
                headerActions = actions,
                onEditFolder = {},
            )
        }
    }

    @Composable
    private fun Page(page: HeaderPage) {
        Box(
            Modifier
                .fillMaxSize()
                .headerPageTransform(page)
                .testTag(page.name)
                .background(MaterialTheme.colorScheme.surfaceContainer),
        )
    }

    private val actions =
        ChatListHeaderActions(
            search = GlobalSearchState(),
            searchOpen = mutableStateOf(false),
            openSearch = {},
            openAccount = {},
            openCatchUp = { navController.navigate(HeaderPage.CatchUp.name) },
            openMentions = { navController.navigate(HeaderPage.Mentions.name) },
            openDrafts = { navController.navigate(HeaderPage.Drafts.name) },
            openUnanswered = { navController.navigate(HeaderPage.Unanswered.name) },
            openDownloads = { navController.navigate(HeaderPage.Downloads.name) },
        )

    private fun backEvent(progress: Float) = BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT)

    private companion object {
        const val CHATS = "chats"

        val SUMMARY = ChatListPreviewData.summaryWithPages.copy(catchUpChats = 12)

        const val GESTURE_FRAMES = 60

        /** Frames after the transition ended, in which nothing may move any more. */
        const val FRAMES_AFTER = 10
        const val TOO_MANY_FRAMES = 300
    }
}

/** What screen readers hear from the button of this page, by which the tests find it. */
internal val HeaderPage.spoken: String
    get() =
        when (this) {
            HeaderPage.CatchUp -> "Catch up, 12 unread chats"
            HeaderPage.Mentions -> "Mentions & replies, 3 chats with unread mentions"
            HeaderPage.Drafts -> "Drafts"
            HeaderPage.Unanswered -> "Unanswered"
            HeaderPage.Downloads -> "Downloads, 3 files"
        }

/** The header buttons' own colors, the chips' outline and Catch-up's container, in a color nothing else has. */
@Composable
private fun Inked(content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    MaterialTheme(
        colorScheme = colors.copy(outline = INK, outlineVariant = INK, primary = INK),
        motionScheme = MaterialTheme.motionScheme,
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
        content = content,
    )
}

internal val INK = Color.Magenta
