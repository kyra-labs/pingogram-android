package dev.kyralabs.pingogram.core.ui.wallpaper

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.domain.model.AccountWallpapers
import dev.kyralabs.pingogram.core.domain.model.ChatAppearance
import dev.kyralabs.pingogram.core.domain.model.ChatWallpaperOverride
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.ui.theme.fillSeed
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf

/**
 * The account's wallpapers, dimmed by [accountDimming] percent in dark theme (kept on the device, as TDLib keeps none
 * for them), and the chat's [own], which wins over them in both themes with its own dimming.
 */
@Immutable
data class ConversationWallpaper(
    val account: AccountWallpapers = AccountWallpapers(),
    val own: ChatWallpaperOverride? = null,
    val accountDimming: Int = ChatAppearance.DEFAULT_WALLPAPER_DIMMING,
    val seeds: ImmutableMap<Long, Int> = persistentMapOf(),
) {
    /** What shows in [dark] theme, its dimming and its seed; a null wallpaper for the theme-color one. */
    fun forTheme(dark: Boolean): ShownWallpaper {
        val wallpaper = own?.wallpaper ?: account.forTheme(dark)
        val dimming = own?.darkThemeDimming ?: accountDimming
        return ShownWallpaper(wallpaper, dimming, seedOf(wallpaper))
    }

    /**
     * The seed the conversation's colors come from, and those of all that belongs to its chat
     * (`docs/adr/0041-chat-colors-from-the-wallpaper.md`): a photo's kept one ([seeds], null until it is found), a
     * fill's from its colors; none for a pattern, drawn in the theme's colors, nor for no wallpaper, so those keep the
     * app's colors.
     */
    private fun seedOf(wallpaper: Wallpaper?): Int? =
        when (wallpaper) {
            is Wallpaper.Photo -> seeds[wallpaper.id]
            is Wallpaper.Fill -> fillSeed(wallpaper.colors.map { it or OPAQUE })
            is Wallpaper.Pattern, null -> null
        }

    private companion object {
        const val OPAQUE = 0xFF shl 24
    }
}

/** A wallpaper to draw, how much it dims in dark theme, and the seed of the conversation's colors (null: the app's). */
data class ShownWallpaper(
    val wallpaper: Wallpaper?,
    val darkThemeDimming: Int,
    val seed: Int? = null,
)
