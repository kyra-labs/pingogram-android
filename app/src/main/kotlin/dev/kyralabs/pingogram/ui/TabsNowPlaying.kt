package dev.kyralabs.pingogram.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.ui.component.floatingNavigationBarInsets
import dev.kyralabs.pingogram.core.ui.component.isCompactWindow
import dev.kyralabs.pingogram.core.ui.component.windowMargin
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.ui.nowplaying.NowPlayingTabsPill
import dev.kyralabs.pingogram.navigation.TopLevelDestination

/**
 * The player pill on the tabs (NA-01, `docs/DESIGN_SYSTEM.md` §6 "Player pill"): what plays while [visible], its two
 * lines going to `onOpen` with the chat and the message, telling `onHeight` the pixels it takes, with Previous if
 * `previous`.
 */
internal typealias TabsPill = @Composable (
    visible: Boolean,
    onOpen: (chatId: Long, messageId: Long) -> Unit,
    onHeight: (Int) -> Unit,
    previous: Boolean,
    modifier: Modifier,
) -> Unit

/** `feature:chat`'s pill of what the app's one player plays, the shell's default. */
internal val NowPlayingPill: TabsPill = { visible, onOpen, onHeight, previous, modifier ->
    NowPlayingTabsPill(visible, onOpen, onHeight, modifier, previous)
}

/**
 * The pill at the bottom of a tab's pane in windows with the navigation rail, which the Chats tab places in its list
 * pane: shown while `visible`, its lines opening the chat through `onOpen` (null: the shell's own way, pushed). Only
 * those windows provide it; above the floating bar the shell places the pill itself.
 */
internal val LocalRailPill =
    staticCompositionLocalOf<(@Composable (visible: Boolean, onOpen: ((Long, Long) -> Unit)?, Modifier) -> Unit)?> {
        null
    }

/**
 * Where the pill sits at the bottom of a pane in windows with the navigation rail: as wide as a column of content
 * gets, `FloatingToolbarDefaults.ScreenOffset` above the system navigation bar, as the floating bar would be, and
 * `spacing.small` from the pane's sides, which have their own margin.
 */
@Composable
private fun Modifier.railPillPlacement(): Modifier =
    widthIn(max = MaterialTheme.sizes.contentMaxWidth)
        .windowInsetsPadding(WindowInsets.navigationBars)
        .padding(bottom = FloatingToolbarDefaults.ScreenOffset)
        .padding(horizontal = MaterialTheme.spacing.small)

/**
 * What plays on the tabs (NA-01), for the app's shell: [pill] above the floating bar ([AboveBar]), at the bottom of the
 * tabs but Chats beside the rail ([BesideRail]), and in Chats' list pane there ([panePill], which the shell provides
 * as [LocalRailPill]); their lines open the chat at the message through [openMessage] unless the pane has its own way.
 * [insets] are what the tabs' content clears at the bottom, the pill's height with the rest.
 */
@Stable
internal class TabsNowPlaying(
    private val pill: TabsPill,
    private val openMessage: (chatId: Long, messageId: Long) -> Unit,
    navigationBars: WindowInsets,
) {
    private val heights = PillHeights()
    private val barInsets = PillInsets(heights, WindowInsets(0, 0, 0, 0))
    private val railInsets =
        PillInsets(heights, navigationBars.add(WindowInsets(bottom = FloatingToolbarDefaults.ScreenOffset)))

    /** The list pane's pill: the pane is as narrow as a phone in portrait, so Previous stays in the media controls. */
    val panePill: @Composable (visible: Boolean, onOpen: ((Long, Long) -> Unit)?, Modifier) -> Unit =
        { visible, onOpen, modifier ->
            pill(visible, onOpen ?: openMessage, { heights.pane = it }, false, modifier.railPillPlacement())
        }

    /** The bottom insets of the tabs' content: the floating bar's and the pill's, or beside the rail the pill's. */
    @Composable
    fun insets(
        floatingBarSpace: Boolean,
        inMainGraph: Boolean,
    ): WindowInsets =
        when {
            floatingBarSpace -> floatingNavigationBarInsets().add(barInsets)
            inMainGraph -> railInsets
            else -> WindowInsets(0, 0, 0, 0)
        }

    /** The pill above the floating bar while [visible], inset as the bar. */
    @Composable
    fun AboveBar(
        visible: Boolean,
        modifier: Modifier = Modifier,
    ) {
        pill(
            visible,
            openMessage,
            { heights.shell = it },
            !isCompactWindow(),
            modifier.windowInsetsPadding(floatingNavigationBarInsets()).padding(horizontal = windowMargin()),
        )
    }

    /** The pill at the bottom of [tab] beside the rail, unless it is Chats, which has it in its list pane. */
    @Composable
    fun BesideRail(
        tab: TopLevelDestination?,
        modifier: Modifier = Modifier,
    ) {
        pill(
            tab != null && tab != TopLevelDestination.Chats,
            openMessage,
            { heights.shell = it },
            !isCompactWindow(),
            modifier.railPillPlacement(),
        )
    }
}

/** A [TabsNowPlaying] of [pill] that lasts while they stay the same. */
@Composable
internal fun rememberTabsNowPlaying(
    pill: TabsPill,
    openMessage: (chatId: Long, messageId: Long) -> Unit,
): TabsNowPlaying {
    val navigationBars = WindowInsets.navigationBars
    return remember(pill, openMessage, navigationBars) { TabsNowPlaying(pill, openMessage, navigationBars) }
}

/**
 * The heights the pills take, in pixels: the shell's ([shell]) and a pane's ([pane]); one shows at a time, the other
 * shrinks away meanwhile, so the taller one counts.
 */
@Stable
internal class PillHeights {
    var shell by mutableIntStateOf(0)
    var pane by mutableIntStateOf(0)

    val tallest: Int get() = maxOf(shell, pane)
}

/**
 * Insets of the pill's height at the bottom, plus what lies [below] it while it shows (on the rail's windows, the
 * system bar and the margin); none while it doesn't. The tabs' content clears them with the floating bar's. The same
 * instance through every change, so the insets local stays equal and recomposes nothing; their users read the height
 * as they measure, so a change only measures them again.
 */
@Stable
internal class PillInsets(
    private val heights: PillHeights,
    private val below: WindowInsets,
) : WindowInsets {
    override fun getLeft(
        density: Density,
        layoutDirection: LayoutDirection,
    ) = 0

    override fun getTop(density: Density) = 0

    override fun getRight(
        density: Density,
        layoutDirection: LayoutDirection,
    ) = 0

    override fun getBottom(density: Density): Int {
        val height = heights.tallest
        return if (height > 0) height + below.getBottom(density) else 0
    }
}
