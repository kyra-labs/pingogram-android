package dev.kyralabs.pingogram.feature.chat.ui.player

/**
 * What plays, shown and controlled outside the conversation: the media notification, the lock screen, headphones' and
 * Bluetooth devices' buttons ([SessionControls] in the app, whose media session also keeps the app running while
 * something plays). What the user does there comes back to [listener]. Main thread only.
 */
internal interface PlaybackControls {
    var listener: Listener?

    /** Shows [playing]; null while nothing is in the player. */
    fun show(playing: NowPlaying?)

    /** Removes the controls: the player is freed, and the app no longer needs to run for it. */
    fun release()

    /** What the user does with the controls. */
    interface Listener {
        fun onPlay()

        fun onPause()

        /** Moves what plays to [positionMillis]. */
        fun onSeek(positionMillis: Long)

        /** Stops what plays for good (the stop button, or the notification dismissed). */
        fun onStop()

        /** Plays the chat's next voice message or song ([NowPlaying.hasNext]). */
        fun onNext()

        /** Plays the chat's previous voice message or song ([NowPlaying.hasPrevious]). */
        fun onPrevious()
    }
}

/**
 * Message [messageId] of chat [chatId] in the player ([isLoaded]) or on its way there: a voice message, a round video
 * message or a song ([kind]) with its [title] and [performer]; [durationMillis] long, played at [speed], at
 * [positionMillis] (read whenever the controls need it). The chat has another one of its kind before it if
 * [hasPrevious], after it if [hasNext].
 */
internal data class NowPlaying(
    val chatId: Long,
    val messageId: Long,
    val kind: Kind,
    val title: String?,
    val performer: String?,
    val isPlaying: Boolean,
    val isLoaded: Boolean,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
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
