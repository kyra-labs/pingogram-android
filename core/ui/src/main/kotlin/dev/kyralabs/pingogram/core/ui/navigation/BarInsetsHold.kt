package dev.kyralabs.pingogram.core.ui.navigation

import android.os.Build
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.graphics.Insets
import androidx.core.view.OnApplyWindowInsetsListener
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Holds the system bars' insets of the Compose content this is composed in while [overlaid] ([BarInsetsHold]): the
 * screen below an overlay keeps its layout while the overlay hides the bars. From Android 11, where the bars' insets
 * are their own; before it they share the IME's, which must pass through untouched.
 */
@Composable
internal fun HoldBarInsets(overlaid: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    // The Compose view takes the window insets itself; its parent, the activity's ComposeView, hands them to it.
    val host = LocalView.current.parent as? View ?: return
    val hold = remember(host) { BarInsetsHold(host) }
    SideEffect { hold.overlaid = overlaid }
    DisposableEffect(hold) { onDispose { hold.close() } }
}

/**
 * Keeps the status, navigation and caption bars' insets that [host] hands to its children as if the bars were shown,
 * while [overlaid] and until the bars are shown again with their animation ended: the screen below an overlay that
 * hides the bars (the media viewer) does not move under it, and what shrinks back into that screen lands where it
 * stays when the bars come back. The other insets (the IME, the display cutout, the gestures, the tappable element)
 * and their animations pass through as they are; while nothing is held, [host] has no listener and changes nothing.
 * Main thread only.
 */
internal class BarInsetsHold(
    private val host: View,
) : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE),
    OnApplyWindowInsetsListener {
    private var holding = false
    private var barsShown = true
    private val barAnimations = mutableListOf<WindowInsetsAnimationCompat>()

    /** Whether an overlay shows: the hold starts with it, and ends after it once the bars are shown and settled. */
    var overlaid = false
        set(value) {
            field = value
            if (value && !holding) hold() else releaseIfSettled()
        }

    /** Ends the hold at once, as its host leaves. */
    fun close() {
        if (holding) release()
    }

    override fun onApplyWindowInsets(
        view: View,
        insets: WindowInsetsCompat,
    ): WindowInsetsCompat {
        barsShown = insets.barsShown()
        val passed = ViewCompat.onApplyWindowInsets(view, insets.withBarsShown())
        releaseIfSettled()
        return passed
    }

    override fun onPrepare(animation: WindowInsetsAnimationCompat) {
        if (animation.typeMask and HELD_TYPES != 0) barAnimations += animation
    }

    override fun onProgress(
        insets: WindowInsetsCompat,
        runningAnimations: List<WindowInsetsAnimationCompat>,
    ): WindowInsetsCompat = insets.withBarsShown()

    override fun onEnd(animation: WindowInsetsAnimationCompat) {
        barAnimations.removeAll { it === animation }
        releaseIfSettled()
    }

    private fun hold() {
        holding = true
        barsShown = ViewCompat.getRootWindowInsets(host)?.barsShown() ?: true
        ViewCompat.setOnApplyWindowInsetsListener(host, this)
        ViewCompat.setWindowInsetsAnimationCallback(host, this)
    }

    /** No overlay shows, and the bars are shown with no animation of theirs running. */
    private val settled: Boolean get() = !overlaid && barsShown && barAnimations.isEmpty()

    private fun releaseIfSettled() {
        if (holding && settled) release()
    }

    private fun release() {
        holding = false
        barAnimations.clear()
        ViewCompat.setWindowInsetsAnimationCallback(host, null)
        ViewCompat.setOnApplyWindowInsetsListener(host, null)
    }
}

/** The bar types [BarInsetsHold] holds. */
private val HELD_TYPES =
    WindowInsetsCompat.Type.statusBars() or
        WindowInsetsCompat.Type.navigationBars() or
        WindowInsetsCompat.Type.captionBar()

private val HELD_TYPE_LIST =
    listOf(
        WindowInsetsCompat.Type.statusBars(),
        WindowInsetsCompat.Type.navigationBars(),
        WindowInsetsCompat.Type.captionBar(),
    )

/** Whether each held bar that has a size is shown in full; a bar with no size has nothing to hold. */
private fun WindowInsetsCompat.barsShown(): Boolean = HELD_TYPE_LIST.none(::isHidden)

private fun WindowInsetsCompat.isHidden(type: Int): Boolean {
    val shown = getInsetsIgnoringVisibility(type)
    return shown != Insets.NONE && (getInsets(type) != shown || !isVisible(type))
}

/** These insets with each held bar shown at its full size; these very insets when every bar already is. */
private fun WindowInsetsCompat.withBarsShown(): WindowInsetsCompat {
    val hidden = HELD_TYPE_LIST.filter(::isHidden)
    if (hidden.isEmpty()) return this
    val builder = WindowInsetsCompat.Builder(this)
    hidden.forEach { type -> builder.setInsets(type, getInsetsIgnoringVisibility(type)).setVisible(type, true) }
    return builder.build()
}
