package dev.kyralabs.pingogram.feature.chat.ui

import android.view.Surface
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * A screen's side of the app's [ChatPlayback] (the conversation's, the pinned messages page's): plays the messages of
 * chat [chatId] that [loaded] holds, and shows the one in the player if it is of that chat ([state]), whichever
 * screen played it. The voice message after one of the chat's [topic] (all of it if null) is of that topic too.
 *
 * The screen owns what it played, paused or moved last: [pause], [onStarted], [onStopped] and [release] (it is
 * gone) act on that only, and failures of what it owns come to it: a failed download or speed not saved to
 * [showError], a file the player cannot play to [showPlaybackFailed].
 */
internal class ScreenPlayback(
    private val playback: ChatPlayback,
    val chatId: Long,
    val topic: MessageTopic?,
    private val loaded: suspend () -> ChatHistory,
    private val showError: (DomainError) -> Unit,
    private val showPlaybackFailed: () -> Unit,
) {
    /** The message of the chat in the player, playing or paused, or on its way there; null when none is. */
    val state: Flow<MessagePlayback?> =
        playback.state.map { it?.takeIf { it.chatId == chatId }?.playback }.distinctUntilChanged()

    /** The messages that can play: those the screen has loaded. */
    suspend fun history(): ChatHistory = loaded()

    fun onError(error: DomainError) = showError(error)

    fun onPlaybackFailed() = showPlaybackFailed()

    /** Plays or pauses message [messageId]; another message in the player stops. */
    fun playPause(messageId: Long) = playback.playPause(this, messageId)

    /** Plays message [messageId] from [fraction] (0–1) of its length. */
    fun seek(
        messageId: Long,
        fraction: Float,
    ) = playback.seek(this, messageId, fraction)

    /** Plays speech at the next speed, now and from now on, saved for the app. */
    fun changeSpeed() = playback.changeSpeed(this)

    /** Pauses what this screen plays, and stops waiting for a file to play (a recording starts). */
    fun pause() = playback.pause(this)

    /** The screen shows again. */
    fun onStarted() = playback.onScreenShown(this, shown = true)

    /** The screen stopped: a voice message or song plays on in the background, a round video message pauses. */
    fun onStopped() = playback.onScreenShown(this, shown = false)

    /** Where the picture of the round video message in the player shows; null for none. */
    var videoSurface: Surface? by playback::videoSurface

    /** Whether the screen is gone ([release]). */
    var isReleased = false
        private set

    /** The screen is gone: what it plays plays on if it can, and stops at its end. */
    fun release() {
        isReleased = true
        playback.release(this)
    }
}
