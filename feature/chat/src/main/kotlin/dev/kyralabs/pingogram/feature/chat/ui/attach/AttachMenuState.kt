package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import dev.kyralabs.pingogram.core.ui.gesture.SettlingOffset
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
import kotlinx.coroutines.CoroutineScope

/**
 * Whether the attach menu shows inside the composer's bar (`docs/DESIGN_SYSTEM.md` §6 "Attach menu"), kept across
 * rotations and process death, and how much of it ([shown]): it grows in and shrinks away on [spec] in [scope], and
 * follows a back gesture ([previewBack]) and a swipe down ([swipe]) in between. [shown] is read in the layout and draw
 * phases only, by the menu's height and by the plus that turns into a close, so neither recomposes as it moves.
 */
@Stable
internal class AttachMenuState(
    private val scope: CoroutineScope,
    private val spec: AnimationSpec<Float>,
    open: Boolean = false,
) {
    var isOpen by mutableStateOf(open)
        private set

    private val growth = SettlingOffset(if (open) 1f else 0f)

    /** How much of the menu's height its place takes: 1 open, 0 closed; the spring runs a little past both. */
    val shown: Float get() = growth.value

    /** Whether the menu is on screen: open, or still shrinking away. */
    val isShown: Boolean by derivedStateOf { isOpen || growth.isSettling || growth.value > 0f }

    /** Whether the options do not all fit between the top bar and what is below the composer, so they scroll. */
    var isCut by mutableStateOf(false)
        private set

    /** Whether the open menu leaves the jump buttons no room below the top bar. */
    val crowdsJumpButtons: Boolean by derivedStateOf { isOpen && roomAbove < jumpButtonsRoom }

    private var roomAbove by mutableIntStateOf(Int.MAX_VALUE)
    private var jumpButtonsRoom by mutableIntStateOf(0)

    /** The top bar's height with its inset, in pixels, which the menu stays below. */
    var topBarHeight by mutableIntStateOf(0)

    /** Asks the attach button for the focus, and the first option. */
    val buttonFocus = FocusRequester()
    val optionFocus = FocusRequester()

    /** Whether the menu took the focus as it opened: for a screen reader or a keyboard, not for a touch. */
    var takesFocus by mutableStateOf(false)

    /** Whether one of the options has the focus. */
    var hasFocus = false

    private var height = 0

    fun open() {
        if (isOpen) return
        isOpen = true
        isCut = false
        roomAbove = Int.MAX_VALUE
        growth.settle(scope, 1f, spec)
    }

    /** Closes the menu, [velocity] its speed if a swipe did; the attach button takes back a focus it had. */
    fun close(velocity: Float = 0f) {
        if (!isOpen) return
        isOpen = false
        if (hasFocus) buttonFocus.requestFocus()
        growth.settle(scope, 0f, spec, velocity)
    }

    /** Closes the menu from its grip's drag, released at [pixelsPerSecond] (down is positive), with that speed. */
    fun closeFlung(pixelsPerSecond: Float) = close(if (height == 0) 0f else -pixelsPerSecond / height)

    /** Follows a back gesture at [progress], down to 90% of the menu's height, as the emoji panel does. */
    fun previewBack(progress: Float) = growth.snapTo(predictiveBackScale(progress))

    /** Back to its whole height, from a cancelled gesture or a swipe too short to close it. */
    fun restore(velocity: Float = 0f) {
        growth.settle(scope, 1f, spec, velocity)
    }

    /**
     * The menu was laid out [height] pixels tall when open in [room] pixels, [isCut] or whole; the jump buttons need
     * [jumpButtonsRoom] pixels.
     */
    fun onMeasured(
        height: Int,
        room: Int,
        isCut: Boolean,
        jumpButtonsRoom: Int,
    ) {
        this.height = height
        this.isCut = isCut
        this.jumpButtonsRoom = jumpButtonsRoom
        roomAbove = room - height
    }

    /**
     * A swipe down on the menu, once its options are scrolled to their top, takes it along; released past
     * [CLOSE_FRACTION] of its height or flung, it closes, else it springs back.
     */
    val swipe: NestedScrollConnection =
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                // A drag back up opens the menu again before it scrolls the options.
                val isBack = source == NestedScrollSource.UserInput && isOpen && shown < 1f && available.y < 0f
                return if (isBack) Offset(0f, dragBy(available.y)) else Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val isDown = source == NestedScrollSource.UserInput && isOpen && available.y > 0f
                return if (isDown) Offset(0f, dragBy(available.y)) else Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val isDragged = isOpen && shown < 1f && !growth.isSettling
                if (!isDragged || height == 0) return Velocity.Zero
                // Downward (positive) flings shrink the menu.
                val velocity = -available.y / height
                val isFar = shown < 1f - CLOSE_FRACTION && velocity <= 0f
                val closes = isFar || velocity < -FLING_HEIGHTS_PER_SECOND
                if (closes) close(velocity) else restore(velocity)
                return available
            }
        }

    /** Moves the menu's top edge by [pixels] with the finger, as far as it goes; how far it went. */
    private fun dragBy(pixels: Float): Float {
        if (height == 0) return 0f
        val before = shown
        growth.dragBy(-pixels / height, range = 0f..1f)
        return (before - shown) * height
    }

    companion object {
        fun saver(
            scope: CoroutineScope,
            spec: AnimationSpec<Float>,
        ): Saver<AttachMenuState, Boolean> =
            Saver(save = { it.isOpen }, restore = { AttachMenuState(scope, spec, open = it) })

        /** A swipe this far (of the menu's height) or more closes it. */
        private const val CLOSE_FRACTION = 0.3f

        /** A fling this fast (menu heights per second) or faster closes it from anywhere. */
        private const val FLING_HEIGHTS_PER_SECOND = 1.5f
    }
}

@Composable
internal fun rememberAttachMenuState(): AttachMenuState {
    val scope = rememberCoroutineScope()
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    return rememberSaveable(saver = AttachMenuState.saver(scope, spec)) { AttachMenuState(scope, spec) }
}
