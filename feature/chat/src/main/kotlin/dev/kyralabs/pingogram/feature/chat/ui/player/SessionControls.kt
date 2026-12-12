package dev.kyralabs.pingogram.feature.chat.ui.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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
import dev.kyralabs.pingogram.core.notifications.NotificationIntents
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.feature.chat.ui.AndroidChatLog
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [PlaybackControls] as a Media3 media session, which Android shows in the media notification and on the lock screen
 * and sends headphones' and Bluetooth devices' buttons to, hosted by [PlaybackService], which keeps the app running
 * while something plays. The session's player is not the ExoPlayer (that lives on a thread of its own): it shows what
 * the app's playback publishes ([show]) and hands what the user does to [listener], all on the main thread.
 *
 * The session is built, and the service started, when something first plays after [release]: the user tapped it, so
 * the app is in the foreground. Media3 then runs the service in the foreground while it plays, and lets it go when it
 * pauses or stops. [release] stops the service and releases the session once the call that asked for it has returned
 * (a dismissed notification asks from inside the session). Media3's `UnstableApi` ([SimpleBasePlayer]) needs the
 * opt-in.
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

        /** The session, for [PlaybackService]; null while nothing needs it. */
        var session: MediaSession? = null
            private set

        /** Counts the sessions built, whose ids must differ while the last one's release waits. */
        private var built = 0

        /** The account, chat and message that tapping the notification opens; null for the app. */
        private var opensOnTap: Triple<Int, Long, Long>? = null

        /** Whether [PlaybackService] was started and not stopped since; it says so when it stops by itself. */
        private var serviceStarted = false

        override fun show(playing: NowPlaying?) {
            val player = player ?: playing?.let { newSession() } ?: return
            player.playing = playing
            playing?.let(::openOnTap)
            if (playing != null && playing.isPlaying && !serviceStarted) startService()
        }

        override fun release() {
            val player = player ?: return
            val session = session
            this.player = null
            this.session = null
            if (serviceStarted) {
                serviceStarted = false
                context.stopService(Intent(context, PlaybackService::class.java))
            }
            handler.post {
                session?.release()
                player.release()
            }
        }

        /** [PlaybackService] stopped, by itself or as told to. */
        fun onServiceStopped() {
            serviceStarted = false
        }

        private fun newSession(): ControlsPlayer {
            val player = ControlsPlayer()
            this.player = player
            opensOnTap = null
            session =
                MediaSession
                    .Builder(context, player)
                    .setId("chat-playback-${++built}")
                    .apply { openApp()?.let(::setSessionActivity) }
                    .build()
            return player
        }

        /** Started from the app only: Android lets no app start a service from the background. */
        private fun startService() {
            try {
                context.startService(Intent(context, PlaybackService::class.java))
                serviceStarted = true
            } catch (refused: IllegalStateException) {
                AndroidChatLog.warn("Playback service not started: ${refused.javaClass.simpleName}")
            }
        }

        /**
         * Tapping the notification opens [playing]'s chat at its message, in its account, once that is known
         * ([NowPlaying.origin]); the app until then.
         */
        private fun openOnTap(playing: NowPlaying) {
            val origin = playing.origin ?: return
            val opens = Triple(origin.slot, playing.chatId, playing.messageId)
            if (opens == opensOnTap) return
            opensOnTap = opens
            NotificationIntents
                .openChatPendingIntent(context, playing.chatId, origin.slot, playing.messageId)
                ?.let { session?.setSessionActivity(it) }
        }

        /** Tapping the notification opens the app. */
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
                    // The chat's previous and next one stand in the playlist, so that Android offers to move to them.
                    .setPlaylist(listOfNotNull(neighbour(playing, PREVIOUS), item(playing), neighbour(playing, NEXT)))
                    .setCurrentMediaItemIndex(playing.index)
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
            ): ListenableFuture<*> {
                val current = playing?.index ?: 0
                return done {
                    when {
                        mediaItemIndex > current -> it.onNext()
                        mediaItemIndex < current -> it.onPrevious()
                        else -> it.onSeek(positionMs.coerceAtLeast(0))
                    }
                }
            }

            override fun handleStop(): ListenableFuture<*> = done { it.onStop() }

            override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()

            private fun done(action: (PlaybackControls.Listener) -> Unit): ListenableFuture<*> {
                listener?.let(action)
                return Futures.immediateVoidFuture()
            }

            private fun item(playing: NowPlaying): MediaItemData {
                val lines = playing.lines()
                val metadata =
                    MediaMetadata
                        .Builder()
                        .setTitle(lines.title.resolve(context.resources))
                        .setArtist(lines.subtitle?.resolve(context.resources))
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

            /** Where the chat's [side] one of [playing] stands in the playlist, if it has one; not loaded. */
            private fun neighbour(
                playing: NowPlaying,
                side: String,
            ): MediaItemData? {
                if (!(if (side == PREVIOUS) playing.hasPrevious else playing.hasNext)) return null
                val id = "${playing.chatId}:${playing.messageId}:$side"
                return MediaItemData
                    .Builder(id)
                    .setMediaItem(MediaItem.Builder().setMediaId(id).build())
                    .build()
            }
        }

        private companion object {
            const val US = 1000L
            const val PREVIOUS = "previous"
            const val NEXT = "next"

            /** Where what plays stands in the playlist: after the previous one, if there is one. */
            val NowPlaying.index get() = if (hasPrevious) 1 else 0

            /** Play and pause, seek, previous and next, stop (the notification dismissed), and what it shows. */
            val Commands: Player.Commands =
                Player.Commands
                    .Builder()
                    .addAll(
                        Player.COMMAND_PLAY_PAUSE,
                        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                        Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                        Player.COMMAND_SEEK_TO_NEXT,
                        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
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
        }
    }
