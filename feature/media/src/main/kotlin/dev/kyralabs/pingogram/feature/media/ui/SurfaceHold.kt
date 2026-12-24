package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Remembers, from one composition of a page to the next, whether its video showed a frame, so that the surface can
 * outlive the playback. Calling [next] again with the same playback gives the same answer.
 */
@Stable
internal class SurfaceHold {
    private var hadFrame = false
    private var generation = 0
    private var holdId = 0
    private var holding = false
    private var released by mutableIntStateOf(0)

    /** The id of the hold in progress, for [release]; null when the surface is the player's or there is none. */
    val held: Int? get() = holdId.takeIf { holding && released != it }

    fun next(
        playback: VideoPlayback?,
        holds: Boolean,
    ): PageSurface? {
        if (playback != null) {
            // The player let go of a surface that was held: the video coming back needs one of its own.
            if (holding) generation++
            holding = false
            hadFrame = playback.showsFrame
            return PageSurface(generation, covered = !playback.showsFrame)
        }
        if (hadFrame && holds) {
            holding = true
            holdId++
        }
        hadFrame = false
        return if (held != null) PageSurface(generation, covered = false) else null
    }

    fun release(id: Int) {
        released = id
    }
}
