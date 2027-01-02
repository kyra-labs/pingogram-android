package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker1D
import dev.kyralabs.pingogram.core.ui.gesture.SettlingOffset
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.haptics.AppHaptics
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import kotlinx.coroutines.CoroutineScope

// Dragging the rows of a lazy list into a new order (chat folders, sticker sets, a forum's pinned topics): the row
// follows the finger in its graphics layer, and passes the rows it crosses, which slide into its place on the list's
// placement springs. Dropped, it settles into its own place on the theme's default spatial spring, from the finger's
// velocity (docs/DESIGN_SYSTEM.md §5: list reordering).

/**
 * The order of a list's rows while one is dragged: [order] (the rows' ids, the dragged one where the finger has taken
 * it so far), the dragged row ([draggedId]) and how far it is from its place in the list ([offset], read in the draw
 * phase). The rows' keys in the lazy list are [rowKey] of their ids. [onDrop] gets the order the finger left as it
 * lifts.
 *
 * Once dropped, the row stays [draggedId] while its [offset] settles to 0 on [settleSpec] in [scope], starting at the
 * finger's velocity, so it keeps its place above the others and its placement stays off until it is in its slot. A
 * new drag takes over from the settle: of the same row, from where it is; of another, with the settling row in its
 * place at once. A row put down in another place than it was taken from is felt ([AppHapticEffect.Landing]).
 */
@Suppress("LongParameterList") // The list, its rows and their keys, haptics, and where and how a drop settles.
@Stable
open class ListReorderState<K : Any>(
    protected val listState: LazyListState,
    protected val haptics: AppHaptics,
    ids: List<K>,
    internal val rowKey: (K) -> Any,
    protected val scope: CoroutineScope,
    protected val settleSpec: AnimationSpec<Float>,
    protected val onDrop: (List<K>) -> Unit,
) {
    var order: List<K> by mutableStateOf(ids)
        protected set

    var draggedId: K? by mutableStateOf(null)
        protected set

    /** The row a finger holds, rather than one settling after a drop. */
    val held: K? get() = draggedId.takeIf { dragging }

    protected val settling = SettlingOffset()

    /** How far the dragged (or settling) row is from its place in the list. */
    open val offset: Float get() = settling.value

    /** The ids the list last gave, which [order] follows whenever no finger holds a row. */
    private var source = ids

    /** [order] as the finger took the row. */
    protected var orderAtStart = ids
        private set

    private var dragging = false

    private val velocity = VelocityTracker1D(isDataDifferential = true)

    /** Takes the list's [ids] as they change: a change while a finger holds a row ends that drag without a drop. */
    internal fun update(ids: List<K>) {
        if (ids == source) return
        source = ids
        if (dragging) {
            dragging = false
            draggedId = null
            settling.snapTo(0f)
            onLost()
        }
        show(ids)
    }

    /** Shows the rows in the list's own order [ids], while no finger holds one. */
    protected open fun show(ids: List<K>) {
        order = ids
    }

    /**
     * A finger takes row [id], [grip] below its upper edge, unless another one is [held]. [isFelt] is off where the
     * long press was felt already, as a list item's own is.
     */
    fun start(
        id: K,
        grip: Float = 0f,
        isFelt: Boolean = true,
    ) {
        if (dragging && draggedId != id) return
        if (draggedId == id) {
            // Caught while it settles: the finger takes it from where it is.
            settling.snapTo(settling.value)
        } else {
            draggedId = id
            settling.snapTo(0f)
        }
        dragging = true
        orderAtStart = order
        velocity.resetTracking()
        if (isFelt) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onTaken(id, grip)
    }

    /** What else happens as a finger takes row [id], [grip] below its upper edge. */
    protected open fun onTaken(
        id: K,
        grip: Float,
    ) = Unit

    /** What else happens as the list changes under the held row, which ends the drag. */
    protected open fun onLost() = Unit

    /**
     * Moves the dragged row by [delta]; [uptimeMillis], the event's time, gives the drop its velocity. A carried row
     * also follows the finger's way [sideways], a little.
     */
    fun drag(
        delta: Float,
        uptimeMillis: Long? = null,
        sideways: Float = 0f,
    ) {
        val id = held ?: return
        uptimeMillis?.let { velocity.addDataPoint(it, delta) }
        settling.dragBy(delta)
        onDragged(id, Offset(sideways, delta))
    }

    /** Gives the dragged row [id] the place it has come to, [moved] further. */
    protected open fun onDragged(
        id: K,
        moved: Offset,
    ) {
        val (dragged, target) = listState.swapTarget(rowKey(id), offset, order.mapTo(HashSet(), rowKey)) ?: return
        val from = order.indexOf(id)
        val to = order.indexOfFirst { rowKey(it) == target.key }
        order = order.toMutableList().apply { add(to, removeAt(from)) }
        // The row takes the target's place in the next layout: keep it under the finger.
        settling.dragBy(dragged.offset.toFloat() - target.offset)
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    /** The finger let go, at [uptimeMillis]: with it, a row whose finger stood still first has no speed anymore. */
    fun end(uptimeMillis: Long? = null) {
        val id = held ?: return
        uptimeMillis?.let { velocity.addDataPoint(it, 0f) }
        dragging = false
        onReleased(id, velocity.calculateVelocity())
    }

    /** Takes the list's own order back: the drop was refused, so the list never had the new one. */
    fun takeBack() {
        if (!dragging) show(source)
    }

    /** Puts row [id] down, let go at [speed]. */
    protected open fun onReleased(
        id: K,
        speed: Float,
    ) {
        onDrop(order)
        if (order != orderAtStart) haptics.perform(AppHapticEffect.Landing)
        settling.settle(scope, 0f, settleSpec, velocity = speed) { draggedId = null }
    }
}

/** The dragged row [key], [offset] from its place, and the row of [keys] under its centre, if it is over another. */
private fun LazyListState.swapTarget(
    key: Any,
    offset: Float,
    keys: Set<Any>,
): Pair<LazyListItemInfo, LazyListItemInfo>? {
    val items = layoutInfo.visibleItemsInfo
    val dragged = items.firstOrNull { it.key == key }
    val center = dragged?.let { it.offset + offset + it.size / 2f }
    val target =
        center?.let {
            items.firstOrNull { item ->
                item.key != key && item.key in keys && center >= item.offset && center < item.offset + item.size
            }
        }
    return if (dragged != null && target != null) dragged to target else null
}

/**
 * A [ListReorderState] for the rows [ids] (keyed [rowKey] in the list), which follows them as they change; one whose
 * rows are carried ([CarriedReorderState]) if it is given a [carry].
 */
@Composable
fun <K : Any> rememberListReorderState(
    listState: LazyListState,
    ids: List<K>,
    rowKey: (K) -> Any,
    carry: RowCarry? = null,
    onDrop: (List<K>) -> Unit,
): ListReorderState<K> {
    val haptics = LocalAppHaptics.current
    val scope = rememberCoroutineScope()
    val settleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val currentOnDrop by rememberUpdatedState(onDrop)
    val currentRowKey by rememberUpdatedState(rowKey)
    val state =
        remember(listState, haptics, settleSpec, carry) {
            val key: (K) -> Any = { currentRowKey(it) }
            val drop: (List<K>) -> Unit = { currentOnDrop(it) }
            if (carry == null) {
                ListReorderState(listState, haptics, ids, key, scope, settleSpec, drop)
            } else {
                CarriedReorderState(listState, haptics, ids, key, scope, settleSpec, carry, drop)
            }
        }
    state.update(ids)
    return state
}

/** Drags row [id] after a long press anywhere on it. */
fun <K : Any> Modifier.dragAfterLongPress(
    state: ListReorderState<K>,
    id: K,
): Modifier =
    pointerInput(state, id) {
        detectDragGesturesAfterLongPress(
            onDragStart = { state.start(id, grip = it.y) },
            onDrag = { change, amount -> state.drag(id, change, amount) },
            onDragEnd = { state.end(id) },
            onDragCancel = { state.end(id) },
        )
    }

/** Drags row [id] as soon as its handle moves. */
fun <K : Any> Modifier.dragHandle(
    state: ListReorderState<K>,
    id: K,
): Modifier =
    pointerInput(state, id) {
        detectDragGestures(
            onDragStart = { state.start(id) },
            onDrag = { change, amount -> state.drag(id, change, amount) },
            onDragEnd = { state.end(id) },
            onDragCancel = { state.end(id) },
        )
    }

/** The finger on row [id] moved by [amount]: the row goes along, if it is the one [ListReorderState.held]. */
private fun <K : Any> ListReorderState<K>.drag(
    id: K,
    change: PointerInputChange,
    amount: Offset,
) {
    change.consume()
    if (held == id) drag(amount.y, change.uptimeMillis)
}

private fun <K : Any> ListReorderState<K>.end(id: K) {
    if (held == id) end()
}
