package dev.kyralabs.pingogram.feature.chat.ui.wallpaper

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import dev.kyralabs.pingogram.core.ui.wallpaper.ChatColorsTheme
import dev.kyralabs.pingogram.core.ui.wallpaper.rememberConversationWallpaper

/**
 * [content] over chat [chatId]'s wallpaper ([LocalConversationWallpaper]) and in its colors ([ChatColorsTheme]): the
 * conversation, which finds a photo's seed at once ([seedAtOnce]), and its pinned messages. A page that shows no
 * wallpaper takes the colors alone.
 */
@Composable
internal fun ConversationColors(
    chatId: Long,
    seedAtOnce: Boolean = false,
    content: @Composable () -> Unit,
) {
    val wallpaper = rememberConversationWallpaper(chatId)
    CompositionLocalProvider(LocalConversationWallpaper provides wallpaper) {
        ChatColorsTheme(wallpaper, seedAtOnce = seedAtOnce, content = content)
    }
}
