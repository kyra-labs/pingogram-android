package dev.kyralabs.pingogram.feature.chat.ui.player

import android.app.PendingIntent
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * [PlaybackControls] as a Media3 media session, which Android sends headphones' and Bluetooth devices' buttons to (and,
 * once a service hosts it, shows in the media notification and on the lock screen). The session's player is not the
 * ExoPlayer (that lives on a thread of its own): it shows what the app's playback publishes ([show]) and hands what the
 * user does to [listener], all on the main thread.
 *
 * The session is built when something first plays after [release], which releases it once the call that asked for it
 * has returned (a stop asks from inside the session). Media3's `UnstableApi` ([SimpleBasePlayer]) needs the opt-in.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Singleton
internal class SessionControls
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : PlaybackControls {
        override var listener: PlaybackControls.Listener? = null

        private val handler = Handler(Looper.getMainLooper())
        private var player: ControlsPlayer? = null

        private var session: MediaSession? = null

        /** Counts the sessions built, whose ids must differ while the last one's release waits. */
        private var built = 0

        override fun show(playing: NowPlaying?) {
            val player = player ?: playing?.let { newSession() } ?: return
            player.playing = playing
        }

        override fun release() {
            val player = player ?: return
            val session = session
            this.player = null
            this.session = null
            handler.post {
                session?.release()
                player.release()
            }
        }

        private fun newSession(): ControlsPlayer {
            val player = ControlsPlayer()
            this.player = player
            session =
                MediaSession
                    .Builder(context, player)
                    .setId("chat-playback-${++built}")
                    .apply { openApp()?.let(::setSessionActivity) }
                    .build()
            return player
        }

        /** What opens the app from the session (the notification's tap, once there is one). */
        private fun openApp(): PendingIntent? =
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE)
            }

        /** The session's player: what [playing] says, on the main thread; what the user does goes to [listener]. */
        private inner class ControlsPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
            var playing: NowPlaying? = null
                set(playing) {
                    field = playing
                    invalidateState()
                }

            override fun getState(): State {
                val playing = playing ?: return Idle
                return State
                    .Builder()
                    .setAvailableCommands(Commands)
                    .setPlaylist(listOf(item(playing)))
                    .setCurrentMediaItemIndex(0)
                    .setContentPositionMs { playing.positionMillis() }
                    .setPlayWhenReady(playing.isPlaying, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                    // On its way, it plays once it is there, as a stream that buffers does.
                    .setPlaybackState(if (playing.isLoaded) Player.STATE_READY else Player.STATE_BUFFERING)
                    .setPlaybackParameters(PlaybackParameters(playing.speed))
                    .build()
            }

            override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> =
                done { if (playWhenReady) it.onPlay() else it.onPause() }

            override fun handleSeek(
                mediaItemIndex: Int,
                positionMs: Long,
                seekCommand: Int,
            ): ListenableFuture<*> = done { it.onSeek(positionMs.coerceAtLeast(0)) }

            override fun handleStop(): ListenableFuture<*> = done { it.onStop() }

            override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()

            private fun done(action: (PlaybackControls.Listener) -> Unit): ListenableFuture<*> {
                listener?.let(action)
                return Futures.immediateVoidFuture()
            }

            private fun item(playing: NowPlaying): MediaItemData {
                val metadata =
                    MediaMetadata
                        .Builder()
                        .setTitle(playing.title?.takeIf { it.isNotBlank() } ?: context.getString(playing.kind.title))
                        .setArtist(playing.performer?.takeIf { it.isNotBlank() })
                        .build()
                return MediaItemData
                    .Builder("${playing.chatId}:${playing.messageId}")
                    .setMediaItem(
                        MediaItem
                            .Builder()
                            .setMediaId("${playing.chatId}:${playing.messageId}")
                            .setMediaMetadata(metadata)
                            .build(),
                    ).setDurationUs(if (playing.durationMillis > 0) playing.durationMillis * US else C.TIME_UNSET)
                    .build()
            }
        }

        private companion object {
            const val US = 1000L

            /** Play and pause, seek, stop (the notification dismissed), and what the notification shows. */
            val Commands: Player.Commands =
                Player.Commands
                    .Builder()
                    .addAll(
                        Player.COMMAND_PLAY_PAUSE,
                        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                        Player.COMMAND_STOP,
                        Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                        Player.COMMAND_GET_TIMELINE,
                        Player.COMMAND_GET_METADATA,
                        Player.COMMAND_RELEASE,
                    ).build()

            /** Nothing in the player: no notification. */
            val Idle: SimpleBasePlayer.State =
                SimpleBasePlayer.State
                    .Builder()
                    .setAvailableCommands(Player.Commands.EMPTY)
                    .setPlaybackState(Player.STATE_IDLE)
                    .build()

            /** What a message without a title of its own shows as. */
            val NowPlaying.Kind.title: Int
                get() =
                    when (this) {
                        NowPlaying.Kind.Voice -> UiR.string.preview_voice_message
                        NowPlaying.Kind.RoundVideo -> UiR.string.preview_video_message
                        NowPlaying.Kind.Song -> UiR.string.preview_audio
                    }
        }
    }
