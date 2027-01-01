package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.gesture.SettlingOffset
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import kotlinx.coroutines.CoroutineScope

/** The numbers of a carried row, from the preview the owner approved (2027-01-01); speeds are in a second. */
object RowCarryTokens {
    /** How far past the group's first or last place a row goes at most, and how soon it gets heavy. */
    val PullLimit = 46.dp
    val PullDistance = 110.dp

    /** How far to the side a row follows the finger at most, as slowly as past the group's ends. */
    val SideLimit = 16.dp

    /** A row let go lands where it would be after this time at its speed, which counts up to [ThrowSpeed]. */
    const val THROW_SECONDS = 0.16f
    val ThrowSpeed = 4_200.dp

    /** How far the rows above and below the gap move away from it. */
    val Gap = 4.dp

    /** The part of its speed a landing row gives to the next one, up to [PushSpeed], and that one to the one after. */
    const val PUSH = 0.35f
    val PushSpeed = 260.dp
    const val PUSH_ON = 0.45f

    /** How near to the list's edge a finger scrolls it, and how fast at the edge itself. */
    val EdgeZone = 72.dp
    val EdgeSpeed = 720.dp

    /** The size of a pressed row, which gives a little, and of one in the hand. */
    const val PRESSED_SCALE = 0.975f
    const val LIFTED_SCALE = 1.03f
}

/**
 * How the rows of a list are carried, for [rememberListReorderState], and what shows of it by the rows' keys
 * ([carriedRow]): how far the row is lifted ([liftOf]), and how those around it give way ([shiftOf], [gapAt]). Read it
 * in the layout or draw phase. Rows at rest have nothing of their own here; with animations off ([isStill]) no row has.
 */
@Stable
class RowCarry internal constructor(
    private val scope: CoroutineScope,
    private val density: Density,
    private val motion: MotionScheme,
    internal val isStill: Boolean,
    slop: Float,
) {
    /** The row in the hand. */
    internal var held: Any? by mutableStateOf(null)
        private set

    /** [held], or the last one until it is down. */
    private var lifted: Any? by mutableStateOf(null)
    private val lifting = SettlingOffset()
    private val givingWay = mutableStateMapOf<Any, GivingWay>()
    private val gap = with(density) { RowCarryTokens.Gap.toPx() }

    internal val pull = with(density) { RowPull(RowCarryTokens.PullLimit.toPx(), RowCarryTokens.PullDistance.toPx()) }

    internal val edge =
        with(density) { EdgeScroll.Edge(RowCarryTokens.EdgeZone.toPx(), RowCarryTokens.EdgeSpeed.toPx(), slop) }

    /** How far to the side the carried row is. */
    internal val sideways =
        SidePull(
            with(density) { RowPull(RowCarryTokens.SideLimit.toPx(), RowCarryTokens.PullDistance.toPx()) },
            scope,
            motion.defaultSpatialSpec(),
        )

    internal val liftSpec: AnimationSpec<Float> get() = motion.fastSpatialSpec()

    /** How far row [key] is lifted: 0 in its place, 1 in the hand, on the fast spatial spring. */
    fun liftOf(key: Any): Float = if (key == lifted) lifting.value else 0f

    /** How far row [key] is from its place, in pixels: away from the gap, and pushed by the row that landed. */
    fun shiftOf(key: Any): Float = givingWay[key]?.let { it.side.value * gap + it.push.value } ?: 0f

    /** Where the gap is beside row [key], and how far it opened: to -1 below the row, to 1 above it; 0 for others. */
    fun gapAt(key: Any): Float = givingWay[key]?.gap?.value ?: 0f

    /** The finger's [speed] as far as it counts. */
    internal fun throwSpeed(speed: Float): Float = speed.within(density, RowCarryTokens.ThrowSpeed)

    /** Whether row [key] is in the hand, or on its way from there: until it is down in its place. */
    fun isLifted(key: Any): Boolean = key == held

    /** Whether row [key] is in the hand or gives way, or still comes to rest from it. */
    internal fun isMoving(key: Any): Boolean = key == lifted || key in givingWay

    internal fun raise(key: Any) {
        held = key
        if (isStill) return
        if (key != lifted) {
            lifting.snapTo(0f)
            lifted = key
        }
        lifting.settle(scope, 1f, liftSpec)
    }

    /** The row is in its place, or has none anymore: it comes down and the group closes. */
    internal fun putDown() {
        held = null
        lifting.settle(scope, 0f, liftSpec) { lifted = null }
        openBetween(emptyList(), emptyList())
    }

    /** Opens the gap between the rows [above] it and those [below], each from the nearest; the others close up. */
    internal fun openBetween(
        above: List<Any>,
        below: List<Any>,
    ) {
        if (isStill) return
        (above + below).forEach { givingWay.getOrPut(it, ::GivingWay) }
        givingWay.toMap().forEach { (key, row) ->
            val side =
                if (key in above) {
                    -1f
                } else if (key in below) {
                    1f
                } else {
                    0f
                }
            val isBeside = key == above.firstOrNull() || key == below.firstOrNull()
            row.side.settle(scope, side, liftSpec) { forgetAtRest(key) }
            row.gap.settle(scope, if (isBeside) side else 0f, liftSpec) { forgetAtRest(key) }
        }
    }

    /** The row landed at [speed]: pushes [next], the rows in its direction from the nearest. */
    internal fun push(
        next: List<Any>,
        speed: Float,
    ) {
        if (isStill) return
        var push = (speed * RowCarryTokens.PUSH).within(density, RowCarryTokens.PushSpeed)
        next.take(PUSHED_ROWS).forEach { key ->
            val row = givingWay.getOrPut(key, ::GivingWay)
            row.push.settle(scope, 0f, motion.defaultSpatialSpec(), velocity = push) { forgetAtRest(key) }
            push *= RowCarryTokens.PUSH_ON
        }
    }

    private fun forgetAtRest(key: Any) {
        val row = givingWay[key] ?: return
        val isInPlace = row.side.value == 0f && row.gap.value == 0f
        if (isInPlace && listOf(row.side, row.gap, row.push).none { it.isSettling }) givingWay.remove(key)
    }

    /** A row that gives way: its [side] of the gap, from -1 above to 1 below; [gap], see [gapAt]; [push], in pixels. */
    private class GivingWay {
        val side = SettlingOffset()
        val gap = SettlingOffset()
        val push = SettlingOffset()
    }
}

/** How far to the side a row is that follows a finger only as [pull] says, and then goes back on [spec]. */
internal class SidePull(
    private val pull: RowPull,
    private val scope: CoroutineScope,
    private val spec: AnimationSpec<Float>,
) {
    private val shown = SettlingOffset()
    private var finger = 0f

    val value: Float get() = shown.value

    fun drag(delta: Float) {
        finger += delta
        shown.snapTo(pull.of(finger))
    }

    fun letGo() {
        finger = 0f
        shown.settle(scope, 0f, spec)
    }
}

/** This speed in pixels a second, as far as [most] either way. */
private fun Float.within(
    density: Density,
    most: Dp,
) = with(density) { coerceIn(-most.toPx(), most.toPx()) }

/** A [RowCarry] for the rows of one list. */
@Composable
fun rememberRowCarry(): RowCarry {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val motion = MaterialTheme.motionScheme
    val isStill = isReducedMotion()
    val slop = LocalViewConfiguration.current.touchSlop
    return remember(density, motion, isStill, slop) { RowCarry(scope, density, motion, isStill, slop) }
}

/** How many rows a landing row pushes. */
private const val PUSHED_ROWS = 2
