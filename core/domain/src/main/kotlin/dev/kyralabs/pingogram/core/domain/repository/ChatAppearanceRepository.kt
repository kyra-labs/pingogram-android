package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.BubbleCorners
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.domain.model.ChatWallpaper
import dev.kyralabs.pingogram.core.domain.model.GroupBubbles

/**
 * Saves how conversations look (`ChatAppearance`, `REQUIREMENTS.md` FR-S1), part of the Appearance settings that
 * [AppearanceRepository] reads back; kept on this device.
 */
interface ChatAppearanceRepository {
    /**
     * Saves message text's [scale] (`ChatAppearance.textScaleOf` puts it on a step); fails with `DomainError.Unknown`
     * if it cannot be written (a full disk).
     */
    suspend fun setChatTextScale(scale: Float): Outcome<Unit>

    /** Saves the bubbles' [corners]; fails as [setChatTextScale] does. */
    suspend fun setBubbleCorners(corners: BubbleCorners): Outcome<Unit>

    /** Saves the conversation's [wallpaper]; fails as [setChatTextScale] does. */
    suspend fun setChatWallpaper(wallpaper: ChatWallpaper): Outcome<Unit>

    /**
     * Saves how much the account's wallpaper dims in dark theme, [percent] kept within 0–100; fails as
     * [setChatTextScale] does.
     */
    suspend fun setWallpaperDimming(percent: Int): Outcome<Unit>

    /** Saves how the experimental look colors groups' bubbles ([bubbles]); fails as [setChatTextScale] does. */
    suspend fun setGroupBubbles(bubbles: GroupBubbles): Outcome<Unit>

    /** Saves how much the conversation's top bar shows ([style]); fails as [setChatTextScale] does. */
    suspend fun setChatHeaderStyle(style: ChatHeaderStyle): Outcome<Unit>

    /** Saves whether groups' shouted words show large ([show]); fails as [setChatTextScale] does. */
    suspend fun setShouts(show: Boolean): Outcome<Unit>
}
