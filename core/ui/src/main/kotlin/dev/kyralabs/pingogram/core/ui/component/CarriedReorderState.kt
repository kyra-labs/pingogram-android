package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import dev.kyralabs.pingogram.core.ui.haptics.AppHaptics
import kotlinx.coroutines.CoroutineScope

/**
 * A [ListReorderState] whose row is carried through its group rather than only dragged (`docs/DESIGN_SYSTEM.md` §5
 * "Carried rows"): it takes the place it is nearest to, and gets heavy past the group's ends.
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
    private val carry: RowCarry,
    onDrop: (List<K>) -> Unit,
) : ListReorderState<K>(listState, haptics, ids, rowKey, scope, settleSpec, onDrop) {
    /** The places the row may take, while a finger holds it: [settling] is then where the finger has it. */
    private var places: RowPlaces? by mutableStateOf(null)

    override val offset: Float get() = places?.let { carry.pull.shown(settling.value, it) } ?: settling.value

    private val keys get() = order.map(rowKey)

    override fun onTaken(id: K) {
        val around = listState.placesAround(keys, order.indexOf(id))
        // Caught while it settles past the group's end, the row stays where it shows.
        settling.snapTo(carry.pull.held(settling.value, around))
        places = around
    }

    override fun onLost() {
        places = null
    }

    override fun onDragged(id: K) {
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
        }
        places = around.from(to)
        return to != from
    }

    override fun onReleased(
        id: K,
        speed: Float,
    ) {
        // From where it shows: past the group's end it has less far to go than the finger.
        settling.snapTo(offset)
        places = null
        super.onReleased(id, speed)
    }
}
