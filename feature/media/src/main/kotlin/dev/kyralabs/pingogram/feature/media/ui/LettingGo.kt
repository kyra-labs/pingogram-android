package dev.kyralabs.pingogram.feature.media.ui

/**
 * The stops the viewer's player has not finished (`VideoPlayer.Listener.onStopped`). Until it has, [MediaPlayback]
 * publishes nothing and starts nothing: the stopped video's surface would leave the composition while the playback
 * thread frees its decoder, and the main thread waits for that thread to give a surface up.
 */
internal class LettingGo<Session : Any> {
    private var stops = 0
    private var waiting: Session? = null

    /** Whether the player is still letting go of something. */
    val isBusy: Boolean get() = stops > 0

    /** The player was told to stop. */
    fun begin() {
        stops++
    }

    /** Whether [session] has to wait to start: it is kept, and comes back from [done]. */
    fun holds(session: Session): Boolean {
        if (isBusy) waiting = session
        return isBusy
    }

    /** The player finished a stop: what waited to start, once it finished the last one; null while it has not. */
    fun done(): Due<Session>? {
        if (stops == 0) return null
        stops--
        return if (stops > 0) null else Due(waiting).also { waiting = null }
    }

    /** What waited for the player: a [session] to start, or none. */
    class Due<Session>(
        val session: Session?,
    )
}
