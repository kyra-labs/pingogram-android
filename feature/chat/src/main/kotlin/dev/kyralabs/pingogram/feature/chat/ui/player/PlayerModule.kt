package dev.kyralabs.pingogram.feature.chat.ui.player

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.domain.repository.PlaybackSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.SharedMediaRepository
import dev.kyralabs.pingogram.feature.chat.ui.AndroidChatLog
import dev.kyralabs.pingogram.feature.chat.ui.ChatPlayback
import javax.inject.Provider
import javax.inject.Singleton

/**
 * The app has one player, so one voice message or song plays at a time in all of it: [ChatPlayback] on an
 * [ExoAudioPlayer], with [RaiseToListen]. Screens play through it, each with a `ScreenPlayback` of its own.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface PlayerModule {
    @Binds
    fun audioPlayer(player: ExoAudioPlayer): AudioPlayer

    @Binds
    fun proximitySensor(sensor: AndroidProximitySensor): ProximitySensor

    @Binds
    fun earpieceRoute(route: AndroidEarpieceRoute): EarpieceRoute

    companion object {
        @Provides
        @Singleton
        fun chatPlayback(
            player: AudioPlayer,
            files: Provider<FileRepository>,
            settings: PlaybackSettingsRepository,
            media: Provider<SharedMediaRepository>,
        ): ChatPlayback = ChatPlayback(player, files::get, settings, media::get, AndroidChatLog)
    }
}
