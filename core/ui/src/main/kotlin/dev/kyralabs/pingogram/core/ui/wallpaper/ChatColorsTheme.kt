package dev.kyralabs.pingogram.core.ui.wallpaper

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.ui.theme.WallpaperColorsTheme
import dev.kyralabs.pingogram.core.ui.theme.isDarkTheme
import kotlinx.coroutines.flow.first

/**
 * [content], a page that belongs to chat [chatId] (its scheduled messages, a group's info), in the colors of its
 * conversation: the wallpaper's where it has a seed, else the app's. Colors only: the page keeps its own backgrounds
 * and never shows the wallpaper. Every page takes them here, so it has the conversation's in its first frame
 * (`docs/ARCHITECTURE.md`, "A chat's colors"); a person's through [PersonColorsTheme].
 */
@Composable
fun ChatColorsTheme(
    chatId: Long,
    content: @Composable () -> Unit,
) = ChatColorsTheme(rememberConversationWallpaper(chatId), content = content)

/**
 * [content], a page that belongs to person [userId] (their profile, the contact editor), in the colors of the private
 * chat with them, wherever it was opened from. The user's own keeps the app's
 * (`docs/adr/0041-chat-colors-from-the-wallpaper.md` §2).
 */
@Composable
fun PersonColorsTheme(
    userId: Long,
    content: @Composable () -> Unit,
) = ChatColorsTheme(rememberPersonWallpaper(userId), content = content)

/**
 * [content] in the colors of [wallpaper] ([WallpaperColorsTheme]). A photo whose seed is not known yet has it found
 * and kept once the page's way in has ended (its back-stack entry is resumed then), so the work never meets the
 * transition's frames; at once with [seedAtOnce], as the conversation does. Without a photo nothing of this runs.
 */
@Composable
fun ChatColorsTheme(
    wallpaper: ConversationWallpaper,
    seedAtOnce: Boolean = false,
    pixels: WallpaperSeedPixels? = null,
    content: @Composable () -> Unit,
) {
    val shown = wallpaper.forTheme(isDarkTheme())
    val photo = shown.wallpaper as? Wallpaper.Photo
    val wallpapers = LocalChatWallpapers.current
    if (photo != null && wallpapers != null) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        PhotoSeedEffect(
            wallpaper = photo,
            seedKnown = shown.seed != null,
            onSeed = wallpapers::keepSeed,
            pixels = pixels ?: rememberCoilWallpaperSeedPixels(),
            awaitTurn = {
                if (!seedAtOnce) lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
            },
        )
    }
    // Until TDLib has told the account's wallpapers (a cold start), one may still come.
    val told = wallpapers == null || wallpaper.own != null || wallpaper.account.isKnown(isDarkTheme())
    WallpaperColorsTheme(shown.seed, awaitsSeed = photo != null || !told, content = content)
}
