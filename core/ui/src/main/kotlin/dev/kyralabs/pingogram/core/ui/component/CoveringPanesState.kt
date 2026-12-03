package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Where [CoveringPanes] stands: whether its cover is wanted ([isCovering]), how far in it is, and a back gesture
 * seeking its way out. [coversFully] is when the layer below costs nothing: the cover is in, settled, and no Back has
 * started. Main thread only.
 */
@Stable
class CoveringPanesState(
    covering: Boolean = false,
) {
    /** How far in the cover is: 0 out, 1 in; read in the draw phase. */
    internal val progress = Animatable(if (covering) 1f else 0f)

    /** Whether the cover is wanted. */
    var isCovering by mutableStateOf(covering)
        private set

    /** A back gesture's progress while one seeks the way out (0 to 1), null otherwise; read in the draw phase. */
    internal var backProgress by mutableStateOf<Float?>(null)
        private set

    /** Whether the cover leaves after a back gesture, so it keeps the gesture's scale and the layer below stays put. */
    internal var leavesByGesture by mutableStateOf(false)
        private set

    /** Where the back gesture was released, which the cover leaves from without a jump. */
    internal var releasedAt by mutableFloatStateOf(0f)
        private set

    /** The cover is in and settled and no Back has started: the layer below is not measured, placed or started. */
    val coversFully: Boolean by derivedStateOf {
        isCovering && backProgress == null && progress.value == 1f && !progress.isRunning
    }

    /** Whether the cover is composed: wanted, or still on its way out. */
    internal val coverShown: Boolean by derivedStateOf { isCovering || progress.value > 0f }

    /** Brings the cover in over the layer below on [spec]. */
    suspend fun cover(spec: AnimationSpec<Float>) {
        isCovering = true
        backProgress = null
        leavesByGesture = false
        progress.animateTo(1f, spec)
    }

    /** Takes the cover away on [spec] (Back by the button, or the end of a back gesture after [startBack]). */
    suspend fun uncover(spec: AnimationSpec<Float>) {
        isCovering = false
        leavesByGesture = backProgress != null
        releasedAt = backProgress ?: 0f
        backProgress = null
        progress.animateTo(0f, spec)
        leavesByGesture = false
    }

    /** A back gesture began: from this frame the layer below is placed and started again, under the cover. */
    fun startBack() {
        backProgress = 0f
    }

    /** The back gesture is at [progress] (0 to 1); the cover follows it. */
    fun seekBack(progress: Float) {
        if (backProgress != null) backProgress = progress.coerceIn(0f, 1f)
    }

    /** The back gesture was cancelled: the cover is in again, and the layer below goes back to costing nothing. */
    fun cancelBack() {
        backProgress = null
    }
}
