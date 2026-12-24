package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.domain.model.ChatWallpaperOverride
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.ui.wallpaper.ChatWallpapers
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * For the goldens of a page in its chat's colors: chat [chatId] has a warm wallpaper of its own, unlike the blue app;
 * no other chat has one. The user is someone else.
 */
fun warmChatWallpapers(chatId: Long): ChatWallpapers {
    val repository = FakeWallpaperRepository()
    val warm = Wallpaper.Fill(1, persistentListOf(0xB4744B, 0xE8C9A0), rotationDegrees = 45)
    repository.setChat(chatId, ChatWallpaperOverride(warm, darkThemeDimming = 0))
    return ChatWallpapers({ repository }, FakeWallpaperSeedRepository()) { MutableStateFlow(chatId + 1) }
}
