package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VectorConverter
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
 * An album at the end that gets taller or lower, as more of its photos come, goes the same way with its upper edge.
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
    private var albumChanges = false
    private val rises = HashMap<Any, RowRise>()

    /**
     * The list measures [items] next, where it had [previous]: the ones below all of those rise, but for one that only
     * moved there. An album that stays the newest entry but has more photos now, or fewer, moves with its new height.
     * While the entries above do not glide, as a bubble's size moves, neither happens.
     */
    fun expect(
        items: List<ChatItem>,
        previous: List<ChatItem>,
    ) {
        if (!moves || changes?.areRunning == true) return
        val newest = previous.first()
        val keys =
            items
                .asSequence()
                .map { it.key }
                .takeWhile { it != newest.key }
                .toSet()
        if (keys.isEmpty()) {
            albumChanges = albumChanges || items.firstOrNull()?.photoCount != newest.photoCount
        } else if (keys.size != items.size && previous.none { it.key in keys }) {
            arriving += keys
        }
    }

    private fun isRising(key: Any) = key in arriving || rises[key]?.glide === way

    /** Whether the list fades the entry with [key] in: on its way up it fades in by itself. */
    fun fadesIn(key: Any): Boolean = moves && !isRising(key)

    /** Whether the list has the entry with [key] glide to a new place: not on its way up, or while a bubble changes. */
    fun glides(key: Any): Boolean = fadesIn(key) && changes?.areRunning != true

    fun riseOf(key: Any): RowRise? = rises[key]

    /** On the list: the entries that arrive, and an album that changes, start their way as it measures them. */
    val onList: Modifier =
        Modifier.layout { measurable, constraints ->
            val before = if (arriving.isEmpty() && !albumChanges) emptyList() else entries()
            val placeable = measurable.measure(constraints)
            when {
                before.isEmpty() -> Unit
                arriving.isEmpty() -> move(before)
                else -> start(before.first())
            }
            arriving = emptySet()
            albumChanges = false
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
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

    /**
     * The album that is the newest entry, the first of those the list had [before], changed its height. The list glides
     * the entries above it but keeps its lower edge in place, so it starts as much lower as it grew, or higher as it
     * shrank: its upper edge stays with them. So do the entries that come into view above as it shrinks.
     */
    private fun move(before: List<LazyListItemInfo>) {
        val album = before.first()
        val entries = entries()
        val taller = entries.find { it.key == album.key }?.let { it.size - album.size } ?: 0
        if (taller == 0) return
        val rise = RowRise(way, alpha = Animatable(1f))
        val others = before.drop(1).mapTo(HashSet()) { it.key }
        entries.forEach { if (it.key !in others) rises.getOrPut(it.key) { rise } }
        way.lengthen(taller)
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

/** How many photos and videos an album has; null for any other entry. */
private val ChatItem.photoCount: Int? get() = (this as? ChatItem.Bubble)?.album?.items?.size

/** On the entry of [rows]' list with [key]: moves it while it is on its way, in a layer of its own only as long. */
internal fun Modifier.rises(
    rows: RisingRows,
    key: Any,
): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            val rise = rows.riseOf(key)
            val distance = rise?.glide?.distance
            if (distance == null) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(distance) { alpha = rise.alpha.value }
            }
        }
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
internal class RowRise(
    val glide: RowGlide,
    val alpha: Animatable<Float, AnimationVector1D>,
)

/**
 * How far entries are below their places ([distance]), null once they are there: step for step what the list's own
 * `animateItem` does with the entries above, in whole pixels, so the two are the same in every frame.
 */
@Stable
internal class RowGlide {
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
