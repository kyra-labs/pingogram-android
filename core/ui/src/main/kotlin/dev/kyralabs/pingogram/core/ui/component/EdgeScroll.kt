package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Scrolls a list while a finger that carries one of its rows is near its edge, the faster the nearer, until the end of
 * the row's group is in sight. It follows the finger itself: the rows change places and the list scrolls under it.
 */
internal class EdgeScroll(
    private val listState: LazyListState,
    private val scope: CoroutineScope,
    private val edge: Edge,
) {
    /**
     * How near to the list's edge a finger scrolls it ([zone]), and how fast at the edge itself, in a second; not
     * before it moved by [slop], so a row that is only held near the edge stays.
     */
    class Edge(
        val zone: Float,
        val speed: Float,
        val slop: Float,
    )

    /** Where in the list the finger is; null while none carries a row. */
    private var finger: Float? = null
    private var takenAt = 0f
    private var hasMoved = false
    private var scrolling: Job? = null

    /** A finger takes row [key], [below] the upper edge of its place. */
    fun take(
        key: Any,
        below: Float,
    ) {
        finger = rowOf(key)?.let { it.offset + below }?.also { takenAt = it }
        hasMoved = false
    }

    fun letGo() {
        finger = null
    }

    /** The finger went [delta] further with a row of the group [keys]. [onScrolled] gets how far the list went. */
    fun move(
        delta: Float,
        keys: () -> List<Any>,
        onScrolled: (Float) -> Unit,
    ) {
        val finger = finger?.plus(delta) ?: return
        this.finger = finger
        hasMoved = hasMoved || abs(finger - takenAt) > edge.slop
        if (!hasMoved || scrolling?.isActive == true || step(keys(), seconds = 1f) == 0f) return
        scrolling =
            scope.launch {
                var last = withFrameNanos { it }
                do {
                    val now = withFrameNanos { it }
                    val step = step(keys(), seconds = (now - last) / NANOS_PER_SECOND)
                    if (step != 0f) onScrolled(listState.dispatchRawDelta(step))
                    last = now
                } while (step != 0f)
            }
    }

    /** How far the list goes in [seconds], negative back to its start: no further than to the end of [keys]. */
    private fun step(
        keys: List<Any>,
        seconds: Float,
    ): Float {
        val finger = finger ?: return 0f
        val layout = listState.layoutInfo
        val end = layout.viewportEndOffset - layout.afterContentPadding
        val up = (1 - finger / edge.zone).coerceIn(0f, 1f)
        val down = (1 - (end - finger) / edge.zone).coerceIn(0f, 1f)
        val above = rowOf(keys.first())?.let { -it.offset.toFloat() } ?: Float.MAX_VALUE
        val below = rowOf(keys.last())?.let { (it.offset + it.size - end).toFloat() } ?: Float.MAX_VALUE
        return if (up > 0) {
            -(up * edge.speed * seconds).coerceAtMost(above.coerceAtLeast(0f))
        } else {
            (down * edge.speed * seconds).coerceAtMost(below.coerceAtLeast(0f))
        }
    }

    private fun rowOf(key: Any) = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
}

private const val NANOS_PER_SECOND = 1_000_000_000f
