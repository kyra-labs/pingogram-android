package dev.kyralabs.pingogram.feature.chat.ui.nowplaying

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.feature.chat.ui.ChatPlayback

/** What the tabs' player pill takes from the app's graph before it has a view model: the app's one player. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface NowPlayingEntryPoint {
    fun chatPlayback(): ChatPlayback
}
