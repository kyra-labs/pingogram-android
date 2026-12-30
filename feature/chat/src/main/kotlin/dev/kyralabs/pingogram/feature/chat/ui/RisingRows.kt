package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import dev.kyralabs.pingogram.feature.chat.ui.translation.BubbleChanges
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * The new entries at the end of [listState]'s list, which rise into it together with the entries above them
 * (`docs/DESIGN_SYSTEM.md` §5.1, Q-13). Those glide up from where they were (`animateItem`), but an entry that was not
 * there has no glide: it starts as far below its place as they have to move, on the same spring and in the same frame,
 * so all move as one and the gaps between them never change.
 *
 * [FollowNewestMessage] says when entries arrive ([expect]). How far they rise is known once the list has measured them
 * ([onList]), before it places any, so no frame shows one at its place already.
 *
 * @property moves false with reduced motion: then every entry is at its place at once.
 */
@Stable
internal class RisingRows(
    private val listState: LazyListState,
    private val changes: BubbleChanges?,
    private val moves: Boolean,
    private val motionScheme: MotionScheme,
    private val scope: CoroutineScope,
) {
    /** The way up all new entries share: one that comes while others still rise only makes it longer. */
    private val way = RowGlide()

    // Not observed: what reads them is composed or placed after they change, in the same frame.
    private var arriving = emptySet<Any>()
    private val rises = HashMap<Any, RowRise>()

    /**
     * The list measures [items] next, where it had [previous]: the ones below all of those rise, but for one that only
     * moved there. While the entries above do not glide, as a bubble's size moves, they do not rise either.
     */
    fun expect(
        items: List<ChatItem>,
        previous: List<ChatItem>,
    ) {
        if (!moves || changes?.areRunning == true) return
        val keys = items.map { it.key }.takeWhile { it != previous.first().key }.toSet()
        if (keys.size == items.size || previous.any { it.key in keys }) return
        arriving += keys
    }

    private fun isRising(key: Any) = key in arriving || rises[key]?.glide === way

    /** The list's [entry] with [key]: on its way up, that stands for the list's own fade and glide until it ends. */
    fun entry(
        scope: LazyItemScope,
        key: Any,
        top: Dp,
    ): Modifier {
        val animates = moves && !isRising(key)
        val glides = animates && changes?.areRunning != true
        return Modifier.entry(scope, motionScheme, top, glides, fadesIn = animates)
    }

    /** On the list: the entries that arrive start their way as it measures them. */
    fun onList(): Modifier =
        Modifier.layout { measurable, constraints ->
            val newest = if (arriving.isEmpty()) null else entries().firstOrNull()
            val placeable = measurable.measure(constraints)
            newest?.let(::start)
            arriving = emptySet()
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }

    /** On the entry with [key]: moves it while it is on its way, in a layer of its own only as long. */
    fun onEntry(key: Any): Modifier =
        Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                val rise = rises[key]
                val distance = rise?.glide?.distance
                if (distance == null) {
                    placeable.place(0, 0)
                } else {
                    placeable.placeWithLayer(distance) { alpha = rise.alpha.value }
                }
            }
        }

    /** The entries that arrive start their way below [newest], which was the newest one before. */
    private fun start(newest: LazyListItemInfo) {
        val entries = entries()
        val above = entries.find { it.key == newest.key }
        // As far as the entry above them moves, or, where it left the screen, by their height.
        val distance = above?.let { it.top - newest.top } ?: entries.lastOrNull { it.key in arriving }?.top ?: 0
        way.lengthen(distance)
        val rise = RowRise(way, alpha = Animatable(0f))
        arriving.forEach { rises[it] = rise }
        scope.launch { rise.alpha.animateTo(1f, motionScheme.fastEffectsSpec()) }
        // Without its time the entry above can be a line shorter, at once. The list glides it from where its lower edge
        // was: it starts that line higher, so its text and the gap over it stay as they are.
        val shorter = newest.size - (above?.size ?: newest.size)
        if (shorter != 0 && !isRising(newest.key)) {
            rises[newest.key] = RowRise(RowGlide(), alpha = Animatable(1f)).also { it.glide.lengthen(-shorter) }
        }
    }

    private fun RowGlide.lengthen(by: Int) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            lengthen(by, motionScheme.defaultSpatialSpec())
            rises.values.removeAll { it.glide === this@lengthen }
        }
    }

    private fun entries(): List<LazyListItemInfo> =
        Snapshot.withoutReadObservation { listState.layoutInfo.visibleItemsInfo }

    /** The upper edge: the reverse layout counts from the bottom. */
    private val LazyListItemInfo.top: Int get() = offset + size
}

/** The [RisingRows] of [listState]'s list, in which [changes] are the bubbles whose size moves. */
@Composable
internal fun rememberRisingRows(
    listState: LazyListState,
    changes: BubbleChanges?,
): RisingRows {
    val moves = !isReducedMotion()
    val motionScheme = MaterialTheme.motionScheme
    val scope = rememberCoroutineScope()
    return remember(listState, changes, moves, motionScheme) {
        RisingRows(listState, changes, moves, motionScheme, scope)
    }
}

/** An entry on its way ([glide]), read as it is placed, and how much of it shows ([alpha]), read as its layer draws. */
private class RowRise(
    val glide: RowGlide,
    val alpha: Animatable<Float, AnimationVector1D>,
)

/**
 * How far entries are below their places ([distance]), null once they are there: step for step what the list's own
 * `animateItem` does with the entries above, in whole pixels, so the two are the same in every frame.
 */
@Stable
private class RowGlide {
    private val animation = Animatable(IntOffset.Zero, IntOffset.VectorConverter)

    var distance by mutableStateOf<IntOffset?>(null)
        private set

    /** Makes the way longer [by] so many pixels, from where it is and at its speed, until its end. */
    suspend fun lengthen(
        by: Int,
        spec: FiniteAnimationSpec<IntOffset>,
    ) {
        val total = (distance ?: IntOffset.Zero) + IntOffset(0, by)
        distance = total
        if (!animation.isRunning) animation.snapTo(total)
        // Under way it goes on without a pause, towards an end that is as much further.
        val end = animation.value - total
        animation.animateTo(end, spec) { distance = value - end }
        distance = null
    }
}
