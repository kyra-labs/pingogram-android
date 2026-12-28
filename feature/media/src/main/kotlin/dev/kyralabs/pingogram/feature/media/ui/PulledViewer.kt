package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.toOffset
import dev.kyralabs.pingogram.core.ui.transition.profilePictureSpec
import kotlinx.coroutines.CoroutineScope
import kotlin.math.abs

/**
 * A viewer of a user's photos, which a finger on its page pulls ([pullsProfilePhoto]). The photo springs back in the
 * viewer's [scope]: its page may go meanwhile, as the photo is deleted, and leaves the next one where it belongs.
 */
internal class PulledViewer(
    val dismiss: DismissState,
    private val spec: AnimationSpec<Offset>,
    private val scope: CoroutineScope,
    private val onBack: () -> Unit,
) {
    /** The pull ended at [velocity] ([DismissState.onPullStopped]). */
    fun onStopped(
        velocity: Offset,
        mayClose: Boolean,
    ) = dismiss.onPullStopped(velocity, spec, scope, mayClose, onBack)
}

/** The viewer that [dismiss] and [onBack] are of, if a pull moves it; null for one that a swipe does. */
@Composable
internal fun rememberPulledViewer(
    dismiss: DismissState,
    onBack: () -> Unit,
): PulledViewer? {
    val scope = rememberCoroutineScope()
    val spec = MaterialTheme.motionScheme.profilePictureSpec<Offset>()
    val isPulled = dismiss.photoPull != null
    return remember(dismiss, spec, scope, onBack, isPulled) {
        if (isPulled) PulledViewer(dismiss, spec, scope, onBack) else null
    }
}

/**
 * The finger on a page of [viewer], a profile photo; nothing without one. Its first movement decides: aside, it turns
 * the page; up or down, the photo follows it in every direction, until it lets go, which may close the viewer, or a
 * second finger takes the photo to zoom it, which never does.
 *
 * It belongs on the page: the photo's zoom, inside, comes first, and the pager, outside, has what is left.
 */
@Composable
internal fun Modifier.pullsProfilePhoto(viewer: PulledViewer?): Modifier {
    if (viewer == null) return this
    val currentViewer by rememberUpdatedState(viewer)
    val dismiss = viewer.dismiss
    var page by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return onPlaced { page = it }.pointerInput(dismiss) {
        awaitEachGesture {
            // Taken already in the first pass, it stopped a page that was turning, and stays with the pager.
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            val finger = page?.let { PullingFinger(it, down) }
            if (finger != null && !dismiss.isDismissed && awaitPull(finger)) {
                dismiss.onDragStarted()
                // From where the finger is: the way it took to decide moves nothing.
                val way = finger.way
                finger.pull(dismiss, way * (1f - viewConfiguration.touchSlop / way.getDistance()))
                val letGo = awaitPullEnd(finger) { finger.pull(dismiss, it) }
                currentViewer.onStopped(finger.fling(viewConfiguration.maximumFlingVelocity), mayClose = letGo)
            }
        }
    }
}

/** The one finger that went [down] on [page], in the window: without a flight, the page moves with the finger. */
private class PullingFinger(
    private val page: LayoutCoordinates,
    down: PointerInputChange,
) {
    private val id = down.id
    private val start = page.localToRoot(down.position)
    private val velocity = VelocityTracker().apply { addPointerInputChange(down) }
    private var at = start

    /** The way it has gone since it went down. */
    val way: Offset get() = at - start

    /**
     * Its change among [changes], if nothing else took it and no other finger is down. The velocity counts every one,
     * the last too: a resting finger sends none, so only the last one tells that it had stopped.
     */
    fun aloneIn(changes: List<PointerInputChange>): PointerInputChange? {
        val change = changes.firstOrNull { it.id == id } ?: return null
        velocity.addPointerInputChange(change)
        return change.takeIf { !it.isConsumed && changes.none { other -> other.id != id && other.pressed } }
    }

    /** Goes where [change] is; the way from where it was. */
    fun moveTo(change: PointerInputChange): Offset {
        val before = at
        at = page.localToRoot(change.position)
        return at - before
    }

    fun pull(
        dismiss: DismissState,
        delta: Offset,
    ) {
        val window = page.findRootCoordinates().size
        dismiss.onPulled(at - window.center.toOffset(), delta, window.height.toFloat())
    }

    /** Its velocity, no more than [fastest] either way. */
    fun fling(fastest: Float): Offset =
        velocity.calculateVelocity(Velocity(fastest, fastest)).let { Offset(it.x, it.y) }
}

/** Whether the first movement of [finger] is up or down; not if something else takes it, or another finger joins. */
private suspend fun AwaitPointerEventScope.awaitPull(finger: PullingFinger): Boolean {
    // The finger going down, which the taps take: only its moves count.
    awaitPointerEvent()
    var change: PointerInputChange?
    do {
        change = finger.aloneIn(awaitPointerEvent().changes)?.takeIf { it.pressed }
        change?.let(finger::moveTo)
    } while (change != null && finger.way.getDistance() <= viewConfiguration.touchSlop)
    val pulls = change != null && abs(finger.way.y) > abs(finger.way.x)
    if (pulls) change.consume()
    return pulls
}

/** Tells [onMoved] the way [finger] goes until it lets go: true; false once another finger or something else has it. */
private suspend fun AwaitPointerEventScope.awaitPullEnd(
    finger: PullingFinger,
    onMoved: (Offset) -> Unit,
): Boolean {
    while (true) {
        val change = finger.aloneIn(awaitPointerEvent().changes)
        if (change == null || change.changedToUp()) return change != null
        onMoved(finger.moveTo(change))
        change.consume()
    }
}
