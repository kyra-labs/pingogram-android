package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.haptics.AppHaptics
import kotlinx.coroutines.CoroutineScope

/**
 * A [ListReorderState] whose row is carried through its group rather than only dragged (`docs/DESIGN_SYSTEM.md` §5
 * "Carried rows"): [carry] lifts it and opens the group around it, it takes the place it is nearest to, and it gets
 * heavy past the group's ends. Near the list's edge the finger scrolls the list. Let go, the row goes to the place
 * nearest to where its speed takes it; as it arrives it is felt, comes down, and pushes the next rows in its direction.
 * If the list takes another order meanwhile, as when the new one is refused, the row goes on to its place in that one
 * from where it shows.
 *
 * The list stays where it is as its rows change places, also when its first row in sight is one of them.
 */
@Suppress("LongParameterList") // Those of [ListReorderState], and how the row is carried.
@Stable
internal class CarriedReorderState<K : Any>(
    listState: LazyListState,
    haptics: AppHaptics,
    ids: List<K>,
    rowKey: (K) -> Any,
    scope: CoroutineScope,
    settleSpec: AnimationSpec<Float>,
    val carry: RowCarry,
    onDrop: (List<K>) -> Unit,
) : ListReorderState<K>(listState, haptics, ids, rowKey, scope, settleSpec, onDrop) {
    /** The places the row may take, while a finger holds it: [settling] is then where the finger has it. */
    private var places: RowPlaces? by mutableStateOf(null)

    override val offset: Float get() = places?.let { carry.pull.shown(settling.value, it) } ?: settling.value

    private val edgeScroll = EdgeScroll(listState, scope, carry.edge)

    /** How fast the row goes, in pixels a second, once let go. */
    private var speed = 0f

    private val keys get() = order.map(rowKey)

    override fun onTaken(
        id: K,
        grip: Float,
    ) {
        edgeScroll.take(rowKey(id), settling.value + grip)
        val around = listState.placesAround(keys, order.indexOf(id))
        // Caught while it settles past the group's end, the row stays where it shows.
        settling.snapTo(carry.pull.held(settling.value, around))
        places = around
        carry.raise(rowKey(id))
        openAround(id)
    }

    override fun onLost() {
        places = null
        edgeScroll.letGo()
        carry.sideways.letGo()
        carry.putDown()
    }

    override fun onDragged(
        id: K,
        moved: Offset,
    ) {
        carry.sideways.drag(moved.x)
        follow(id)
        edgeScroll.move(moved.y, ::keys) { scrolled ->
            // The row's place went with the list, the finger did not.
            settling.dragBy(scrolled)
            follow(id)
        }
    }

    private fun follow(id: K) {
        if (moveTo(id, settling.value)) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    /** Gives row [id] the place nearest to [top], and says whether it is another one. */
    private fun moveTo(
        id: K,
        top: Float,
    ): Boolean {
        val from = order.indexOf(id)
        val around = listState.placesAround(keys, from)
        val to = around.nearestTo(top)
        if (to != from) {
            listState.keepPlace(keys)
            order = order.toMutableList().apply { add(to, removeAt(from)) }
            settling.dragBy(-around.topOf(to))
            openAround(id)
        }
        places = around.from(to)
        return to != from
    }

    private fun openAround(id: K) {
        val at = order.indexOf(id)
        val inSight = listState.layoutInfo.visibleItemsInfo.map { it.key }
        carry.openBetween(
            above = keys.take(at).asReversed().filter(inSight::contains),
            below = keys.drop(at + 1).filter(inSight::contains),
        )
    }

    override fun onReleased(
        id: K,
        speed: Float,
    ) {
        val thrown = carry.throwSpeed(speed)
        val pulledBack = offset - settling.value
        moveTo(id, settling.value + thrown * RowCarryTokens.THROW_SECONDS)
        places = null
        edgeScroll.letGo()
        carry.sideways.letGo()
        settling.snapTo(settling.value + pulledBack)
        onDrop(order)
        this.speed = thrown
        settle(id)
    }

    // Called as the list composes, which must not follow its scrolling for it.
    override fun show(ids: List<K>) =
        Snapshot.withoutReadObservation {
            val id = draggedId
            val way = if (id == null) 0f else listState.wayOf(rowKey(id), keys, ids.map(rowKey))
            if (way != 0f) listState.keepPlace(keys)
            super.show(ids)
            if (id != null && way != 0f) {
                settling.dragBy(-way)
                if (carry.held == rowKey(id)) openAround(id)
                settle(id)
            }
        }

    /** Takes row [id] to its place from where it shows, at its [speed]; it lands there once. */
    private fun settle(id: K) {
        val from = settling.value
        settling.settle(
            scope,
            target = 0f,
            settleSpec,
            velocity = speed,
            onStep = { value, speedNow ->
                speed = speedNow
                if (carry.held == rowKey(id) && value * from <= 0f) land(id)
            },
        ) { draggedId = null }
    }

    private fun land(id: K) {
        if (order != orderAtStart) haptics.perform(AppHapticEffect.Landing)
        carry.putDown()
        val at = order.indexOf(id)
        // The list may have lost the row on its way.
        if (at < 0) return
        carry.push(if (speed > 0) keys.drop(at + 1) else keys.take(at).asReversed(), speed)
    }
}
