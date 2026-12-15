package dev.kyralabs.pingogram.feature.chat.ui.gif

import android.os.Build
import android.os.Trace

/**
 * The trace markers of the GIFs that play in their bubbles (`docs/PERFORMANCE.md` §9), so a trace of
 * `ConversationScrollBenchmark` shows what their decoders did around a long frame: the counter [PLAYING], and sections
 * on the decoder's thread around a GIF's [START] and each [LOOP]. Never one per frame: they cost a check of a flag
 * while no trace records the app, at a GIF's start, end and loop, and record only on Android 10 and later.
 */
internal object GifTrace {
    /** How many decoders play a GIF on its bubble's surface. */
    const val PLAYING = "chat.gifs.playing"

    /** A decoder configured for a GIF's surface and started, whether made for it ([CREATE]) or kept from another. */
    const val START = "chat.gifDecoder.start"

    /** Inside [START], a decoder made because none was kept. */
    const val CREATE = "chat.gifDecoder.create"

    /** A GIF's decoder flushed at its end, to play it again from its first frame. */
    const val LOOP = "chat.gifDecoder.loop"

    /** The GIFs playing in every conversation, as [PLAYING]. */
    val playing = PlayingGifs(::setPlatformCounter)

    inline fun <T> section(
        name: String,
        block: () -> T,
    ): T {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !Trace.isEnabled()) return block()
        Trace.beginSection(name)
        try {
            return block()
        } finally {
            Trace.endSection()
        }
    }

    private fun setPlatformCounter(
        name: String,
        value: Long,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Trace.isEnabled()) Trace.setCounter(name, value)
    }
}

/**
 * How many GIFs play, from any decoder's thread: each start and stop sets [counter] to the new count as
 * [GifTrace.PLAYING]. Counted whether or not a trace records, so one begun while GIFs play reads the right count from
 * the next change; counted and set under one lock, so the values set follow each other in the order they changed.
 */
internal class PlayingGifs(
    private val counter: (name: String, value: Long) -> Unit,
) {
    private var count = 0

    /** A GIF began to play. */
    fun started() = change(1)

    /** A GIF stopped playing, whether it ended, failed or was cancelled. */
    fun stopped() = change(-1)

    private fun change(by: Int) =
        synchronized(this) {
            count += by
            counter(GifTrace.PLAYING, count.toLong())
        }
}
