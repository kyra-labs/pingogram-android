package dev.kyralabs.pingogram.feature.chat.ui

import android.view.accessibility.AccessibilityManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyHiding

/**
 * Where the row of long-pressed message [messageId] was in the window ([bounds]) when its actions were asked for, how
 * far down it was pressed ([pressedAt], null for a key), and the row in its list ([row], null without one).
 */
@Immutable
internal data class LiftAnchor(
    val messageId: Long,
    val bounds: Rect,
    /** Whether the privacy screen hides the message now, read as its row's changes; nothing hidden by default. */
    val privacy: () -> PrivacyHiding = { PrivacyHiding.None },
    val pressedAt: Float? = null,
    val row: LiftedRow? = null,
    /** How the row's bubble showed the press, which fades in the copy as it does in the row. */
    val press: BubblePress? = null,
)

/**
 * The lifted message of the conversation's floating message menu (`docs/DESIGN_SYSTEM.md` §6 "Message actions"):
 * which message a tap or a long press lifted and where it was ([anchor]), and how far the menu shows ([visibility],
 * from 0 hidden to 1 shown), which the conversation's blur and the menu's scrim follow in the draw phase.
 *
 * Either lifts its message ([lift]) unless the actions belong in their bottom sheet: where the user wants them there
 * ([opensFromBottom], asked each time), with a screen reader that explores by touch (TalkBack), and in windows shorter
 * than `sizes.messageMenuMinWindowHeight` (phones in landscape), where the message, its reactions and its menu would
 * not fit together. Without [accessibility] and [window] (previews, tests), each of them lifts.
 *
 * Where it [showsPartMenus] (the conversation, its pinned and scheduled pages), a long press on a link or a bot's
 * button of a message opens that part's own menu instead ([link]), and a tap on a link of a message's text that would
 * leave Pingogram asks first ([tappedLink]).
 */
@Stable
internal class MessageLiftState(
    anchor: LiftAnchor? = null,
    private val accessibility: AccessibilityManager? = null,
    private val window: WindowInfo? = null,
    private val minWindowHeight: Int = 0,
    val showsPartMenus: Boolean = false,
    private val opensFromBottom: () -> Boolean = { false },
) {
    /** The text selected in the list, by holding a word of it. */
    val textSelection = MessageTextSelection()

    /** The link whose menu a long press opened ([showLink]), until it closes; null for none. */
    var link by mutableStateOf<PressedPart.Link?>(null)
        private set

    /** The lifted message, until its actions close; null when they open in their sheet. */
    var anchor by mutableStateOf(anchor)
        private set

    /** The sheet of a message's actions, with which the list moves up ([keepsMessageAboveSheet]); null for none. */
    var sheet by mutableStateOf<SheetOverMessage?>(null)

    /** The message pressed last, and how far below its row's top edge. */
    private var pressed: Pair<Long, Float>? = null

    /** How far the floating menu shows, 0 to 1. Read in the draw phase only. */
    var visibility by mutableFloatStateOf(0f)

    /** What the menu shows the floating copy of the lifted message through; null while there is no copy. */
    private var copy by mutableStateOf<LiftedWindow?>(null)

    /**
     * Whether the floating menu takes the focus as it opens, so that Esc closes it and the keyboard moves through it:
     * when a key or a mouse's secondary button asked for it ([lift]), not a touch, which leaves the keyboard alone.
     */
    var takesFocus: Boolean = false
        private set

    /** What was touched on the page, for the taps that wait. */
    val touches = PageTouches()

    /** Finds the row at some bounds in the window in its list ([liftViewport]); null without a list. */
    var rowAt: ((Rect) -> LiftedRow?)? = null

    /**
     * Whether a message's actions show, in the floating menu or in their sheet, from their first frame until they are
     * gone ([HoldListUnderActions]): what the list then holds back.
     */
    var showsMenu by mutableStateOf(false)

    /** Gives the focus back to the message whose key opened the menu, once the menu is gone ([clear]). */
    private var returnFocus: (() -> Unit)? = null

    /**
     * Lifts message [messageId] from its [row] in the window, where the floating menu suits the window. A key or a
     * mouse asked for it if [takesFocus]; [returnFocus], where a key did, gives the focus back to the message. Its
     * copy stays hidden while its row's [privacy] says so (`REQUIREMENTS.md` FR-X25).
     */
    fun lift(
        messageId: Long,
        row: PressedRow?,
        takesFocus: Boolean = false,
        returnFocus: (() -> Unit)? = null,
        privacy: () -> PrivacyHiding = { PrivacyHiding.None },
    ) {
        val lifted =
            row?.takeIf { canLift() }?.let {
                LiftAnchor(messageId, it.bounds, privacy, it.at, rowAt?.invoke(it.bounds), it.press)
            }
        anchor = lifted
        pressed = row?.at?.let { messageId to it - row.bounds.top }
        this.takesFocus = lifted != null && takesFocus
        this.returnFocus = returnFocus.takeIf { lifted != null }
    }

    /**
     * How far below its row's top edge message [messageId] was pressed for the actions that open now; null where it
     * wasn't: a key, a screen reader or a button asked for them.
     */
    fun pressedAt(messageId: Long): Float? = pressed?.takeIf { it.first == messageId }?.second

    /** The sheet of a message's actions is gone, and with it where the message was pressed. */
    fun forgetPress() {
        pressed = null
    }

    /**
     * The link of a message's text that was tapped, which "Open this link?" asks about ([TappedLinkDialog]) until it
     * closes; null for none.
     */
    var tappedLink by mutableStateOf<String?>(null)
        private set

    /** Asks whether to open [url], a link of a message's text that was tapped. */
    fun askToOpen(url: String) {
        tappedLink = url
    }

    /** "Open this link?" is gone. */
    fun closeTappedLink() {
        tappedLink = null
    }

    /** Opens the menu of [link], at the link. */
    fun showLink(link: PressedPart.Link) {
        this.link = link
    }

    /** The link's menu is gone. */
    fun closeLink() {
        link = null
    }

    /**
     * The menu shows the copy of the lifted message through [window] from the next frame drawn on
     * ([rememberLiftedWindow]); null once the copy is gone.
     */
    fun showCopy(window: LiftedWindow?) {
        copy = window
    }

    /**
     * Whether the floating copy stands in for message [messageId], whose row then draws nothing the copy shows; not for
     * one taller than its room, whose copy fades in and out over it. Read in the draw phase only.
     */
    fun standsInFor(messageId: Long): Boolean {
        if (anchor?.messageId != messageId) return false
        return copy?.isTall == false
    }

    /** The menu is gone: nothing lifted, nothing blurred, and the focus back where a key had it. */
    fun clear() {
        anchor = null
        visibility = 0f
        takesFocus = false
        pressed = null
        val back = returnFocus
        returnFocus = null
        back?.invoke()
    }

    private fun canLift(): Boolean {
        val touchExploration = accessibility?.run { isEnabled && isTouchExplorationEnabled } == true
        val height = window?.containerSize?.height ?: Int.MAX_VALUE
        return !touchExploration && height >= minWindowHeight && !opensFromBottom()
    }
}

/** The conversation's [MessageLiftState], aware of screen readers and of the window's height, with links' menus. */
@Composable
internal fun rememberMessageLiftState(): MessageLiftState {
    val context = LocalContext.current
    val window = LocalWindowInfo.current
    val minHeight = MaterialTheme.sizes.messageMenuMinWindowHeight
    val density = LocalDensity.current
    // Not a key: a choice changed meanwhile keeps the text that is selected, and the list where it is.
    val style by rememberUpdatedState(LocalMessageMenuStyle.current)
    return remember(context, window, minHeight, density) {
        MessageLiftState(
            accessibility = context.getSystemService(AccessibilityManager::class.java),
            window = window,
            minWindowHeight = with(density) { minHeight.roundToPx() },
            showsPartMenus = true,
            opensFromBottom = { style == MessageMenuStyle.FromBottom },
        )
    }
}

/** Tells the list under them that a message's actions show, for as long as this does ([MessageLiftState.showsMenu]). */
@Composable
internal fun HoldListUnderActions(lift: MessageLiftState) {
    DisposableEffect(lift) {
        lift.showsMenu = true
        onDispose { lift.showsMenu = false }
    }
}

/**
 * [content] with its endless animations held still while the floating menu shows over it ([LocalAnimationsPaused]):
 * the blur ([blurBehindMenu]) is then drawn once, not again for every frame of a sticker or the typing dots. A pause
 * from around it holds them too.
 */
@Composable
internal fun PausedUnderMenu(
    lift: MessageLiftState,
    content: @Composable () -> Unit,
) {
    val outer = LocalAnimationsPaused.current
    val paused = remember(lift, outer) { { lift.visibility > 0f || outer() } }
    CompositionLocalProvider(LocalAnimationsPaused provides paused, content = content)
}
