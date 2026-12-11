package dev.kyralabs.pingogram.feature.chat.ui.player

/**
 * What plays, shown and controlled outside the conversation: headphones' and Bluetooth devices' buttons, the media
 * notification and the lock screen ([SessionControls] in the app). What the user does there comes back to [listener].
 * Main thread only.
 */
internal interface PlaybackControls {
    var listener: Listener?

    /** Shows [playing]; null while nothing is in the player. */
    fun show(playing: NowPlaying?)

    /** Removes the controls: the player is freed. */
    fun release()

    /** What the user does with the controls. */
    interface Listener {
        fun onPlay()

        fun onPause()

        /** Moves what plays to [positionMillis]. */
        fun onSeek(positionMillis: Long)

        /** Stops what plays for good (the stop button, or the notification dismissed). */
        fun onStop()
    }
}

/**
 * Message [messageId] of chat [chatId] in the player ([isLoaded]) or on its way there: a voice message, a round video
 * message or a song ([kind]) with its [title] and [performer]; [durationMillis] long, played at [speed], at
 * [positionMillis] (read whenever the controls need it).
 */
internal data class NowPlaying(
    val chatId: Long,
    val messageId: Long,
    val kind: Kind,
    val title: String?,
    val performer: String?,
    val isPlaying: Boolean,
    val isLoaded: Boolean,
    val durationMillis: Long,
    val speed: Float,
    val positionMillis: () -> Long,
) {
    enum class Kind {
        Voice,
        RoundVideo,
        Song,
    }
}
