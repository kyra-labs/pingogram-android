package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import dev.kyralabs.pingogram.core.ui.theme.MOTION_REST_THRESHOLD_PX
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What the finger's velocity does to a picture on its way back: its part along the way home starts the flight's
 * [progress] (per second), and the rest swings the picture out in a [bow] (pixels per second) and back.
 */
@Immutable
internal data class ProfilePictureThrow(
    val progress: Float,
    val bow: Offset,
)

/**
 * The finger's velocity as a profile picture's flight from [held] to [home] on [spring] takes it: no faster than what
 * keeps the landing picture at [LEAST_LANDING_SIZE] of its home's size ([maxProfileThrow]), nor the bow than that.
 */
internal fun MediaFlightHold.thrownHome(
    home: MediaFlightEnd,
    held: MediaFlightEnd,
    spring: FiniteAnimationSpec<Float>,
): ProfilePictureThrow {
    val most = maxProfileThrow(spring, home, held)
    val way = home.picture.center - held.picture.center
    val along = thrownTowards(home, held)
    val across = velocity + way * along
    val fastest = most * way.getDistance()
    val speed = across.getDistance()
    return ProfilePictureThrow(
        progress = along.coerceAtLeast(-most),
        bow = if (speed > fastest) across * (fastest / speed) else across,
    )
}

/**
 * Swings a picture's [bow] out at [velocity] and back, on its flight's [spring]; nothing while it has none.
 * Undispatched, so it starts in the same frame as the way home, and a throw goes on without a jolt.
 */
internal fun CoroutineScope.swing(
    bow: Animatable<Offset, AnimationVector2D>,
    spring: FiniteAnimationSpec<Float>,
    velocity: Offset,
) {
    val spec = bowSpec(spring)
    if (spec != null && (bow.value != Offset.Zero || velocity != Offset.Zero)) {
        launch(start = CoroutineStart.UNDISPATCHED) { bow.animateTo(Offset.Zero, spec, velocity) }
    }
}

/**
 * The bow's spring beside a flight's [spring]: as stiff and as damped, at rest under the same part of a pixel. Null
 * for a spec that is no spring: it takes no velocity, so there is no bow.
 */
internal fun bowSpec(spring: FiniteAnimationSpec<Float>): FiniteAnimationSpec<Offset>? =
    (spring as? SpringSpec<Float>)?.let {
        spring(it.dampingRatio, it.stiffness, Offset(MOTION_REST_THRESHOLD_PX, MOTION_REST_THRESHOLD_PX))
    }

/**
 * How far past its home (a progress under 0) a picture on its way from [viewer] still gets smaller: at
 * [LEAST_LANDING_SIZE] of [home]'s size. Beyond that only its place follows the spring.
 */
internal fun leastSizeProgress(
    home: MediaFlightEnd,
    viewer: MediaFlightEnd,
): Float =
    max(
        leastSizeProgress(home.visible.width, viewer.visible.width),
        leastSizeProgress(home.visible.height, viewer.visible.height),
    )

private fun leastSizeProgress(
    home: Float,
    viewer: Float,
): Float = if (viewer > home) -(1f - LEAST_LANDING_SIZE) * home / (viewer - home) else Float.NEGATIVE_INFINITY

/**
 * The fastest a throw may start a profile picture's flight from [held] to [home], in progress per second: up to a
 * message's ([maxThrow]), less the larger the picture is beside its home, whose size the spring's dip is measured
 * against. Where the dip is too deep without a throw, none is taken, and [leastSizeProgress] keeps the size.
 */
internal fun maxProfileThrow(
    spring: FiniteAnimationSpec<Float>,
    home: MediaFlightEnd,
    held: MediaFlightEnd,
): Float {
    if (spring !is SpringSpec<Float> || spring.dampingRatio >= 1f) return maxThrow(spring)
    val unthrown = overshoot(spring.dampingRatio, thrown = 0f)
    val fastest = overshoot(spring.dampingRatio, thrown = 1f)
    val room = -leastSizeProgress(home, held)
    // The dip deepens slower at first than this line, so what it allows is always within the room.
    return maxThrow(spring) * ((room - unthrown) / (fastest - unthrown)).coerceIn(0f, 1f)
}

/**
 * How far past its end a spring of [damping] (under 1) goes, as a share of its way, when it starts at [thrown] times
 * its natural frequency towards it.
 */
private fun overshoot(
    damping: Float,
    thrown: Float,
): Float {
    val swing = sqrt(1f - damping * damping)
    val start = (damping - thrown) / swing
    // The first time it stands still after it started, in turns of the swing.
    val turn = atan2(-thrown, swing + damping * start).let { if (it <= 0f) it + PI.toFloat() else it }
    return -exp(-damping * turn / swing) * (cos(turn) + start * sin(turn))
}

/** How small a landing profile picture gets beside its home, however deep the spring dips. */
internal const val LEAST_LANDING_SIZE = 2f / 3f

/**
 * Lets go of what the finger had hold of, on [spring], as a profile picture turns round on its way back: it goes on
 * from where it is. A finger that takes hold meanwhile keeps its own.
 */
internal suspend fun MediaFlight.letGo(spring: FiniteAnimationSpec<Float>) {
    val held = hold
    var last = held
    animate(initialValue = 1f, targetValue = 0f, animationSpec = spring) { value, _ ->
        if (hold == last) {
            last = held.at(value.coerceAtLeast(0f))
            hold = last
        }
    }
}
