package dev.kyralabs.pingogram.feature.chat.ui.gif

import android.view.Surface
import androidx.compose.ui.unit.IntSize

/** Plays GIFs (Telegram's MP4 animations) on surfaces, muted and looping. */
internal interface GifPlayers {
    /**
     * Plays the animation at [path] on [surface] until cancelled. Returns early, without throwing, when it cannot be
     * played (no video track, a format the decoder refuses, a decoder failing): the bubble then keeps its still.
     * [onDisplaySize] hears the size the file says it is shown at ([videoDisplaySize]), before the first frame.
     */
    suspend fun play(
        path: String,
        surface: Surface,
        onDisplaySize: (IntSize) -> Unit = {},
    )

    /** Releases the decoders kept for reuse. */
    fun close()
}
