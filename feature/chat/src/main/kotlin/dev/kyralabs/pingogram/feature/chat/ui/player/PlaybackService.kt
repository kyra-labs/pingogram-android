package dev.kyralabs.pingogram.feature.chat.ui.player

import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dagger.hilt.android.AndroidEntryPoint
import dev.kyralabs.pingogram.feature.chat.R
import javax.inject.Inject

/**
 * Keeps the app running while a voice message, round video message or song plays on outside its conversation
 * (NA-01): Media3 runs it in the foreground, of type mediaPlayback, while the session of
 * [SessionControls] plays, with the session's media notification, and lets it go to the background when that pauses.
 * [SessionControls] starts it when something starts playing and stops it when the player is freed. Private: only the
 * app's own session is in it, and Android's media controls reach that session without binding here.
 *
 * Swiping the app away from the recent apps while nothing plays pauses and stops it (Media3's default); while something
 * plays, it plays on. The notification's channel is Media3's, named for what it shows ([R.string.playback_channel]).
 */
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {
    @Inject
    internal lateinit var controls: SessionControls

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider
                .Builder(this)
                .setChannelId(CHANNEL_ID)
                .setChannelName(R.string.playback_channel)
                .build(),
        )
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        // Android starts it again after the app's process was gone, with nothing left to play.
        val session = controls.session ?: return START_NOT_STICKY.also { stopSelf() }
        if (!isSessionAdded(session)) addSession(session)
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = controls.session

    override fun onDestroy() {
        controls.onServiceStopped()
        super.onDestroy()
    }

    private companion object {
        /** Kept forever, as Android keeps a channel's settings by id. */
        const val CHANNEL_ID = "playback"
    }
}
