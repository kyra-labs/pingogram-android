package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.kyralabs.pingogram.core.domain.model.BubbleCorners
import dev.kyralabs.pingogram.core.domain.model.ChatAppearance
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.domain.model.ChatWallpaper
import dev.kyralabs.pingogram.core.domain.model.GroupBubbles
import dev.kyralabs.pingogram.core.domain.repository.ChatAppearanceRepository

/**
 * Saves how conversations look in the settings file of [DataStoreAppearanceRepository], which reads them back with the
 * rest of the Appearance settings and hands these setters to this class.
 */
internal class DataStoreChatAppearanceRepository(
    private val dataStore: DataStore<Preferences>,
) : ChatAppearanceRepository {
    override suspend fun setChatTextScale(scale: Float) =
        dataStore.saveAppearance { it[CHAT_TEXT_SCALE] = ChatAppearance.textScaleOf(scale) }

    override suspend fun setBubbleCorners(corners: BubbleCorners) =
        dataStore.saveAppearance {
            it[BUBBLE_CORNERS] =
                corners.name
        }

    override suspend fun setChatWallpaper(wallpaper: ChatWallpaper) =
        dataStore.saveAppearance {
            it[CHAT_WALLPAPER] =
                wallpaper.name
        }

    override suspend fun setWallpaperDimming(percent: Int) =
        dataStore.saveAppearance { it[WALLPAPER_DIMMING] = percent.coerceIn(0, ChatAppearance.MAX_WALLPAPER_DIMMING) }

    override suspend fun setGroupBubbles(bubbles: GroupBubbles) =
        dataStore.saveAppearance {
            it[GROUP_BUBBLES] =
                bubbles.name
        }

    override suspend fun setChatHeaderStyle(style: ChatHeaderStyle) =
        dataStore.saveAppearance { it[CHAT_HEADER_STYLE] = style.name }

    override suspend fun setShouts(show: Boolean) = dataStore.saveAppearance { it[SHOUTS] = show }
}
