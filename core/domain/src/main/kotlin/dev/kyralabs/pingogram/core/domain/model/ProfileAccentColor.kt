package dev.kyralabs.pingogram.core.domain.model

/**
 * A profile color Telegram has (td_api.tl `profileAccentColor`): its [id] and the first color of its palette in light
 * and in dark theme (24-bit RGB; null where Telegram sent none). Pingogram draws a profile color in the sender hue
 * nearest that color, never in Telegram's own colors (`docs/DESIGN_SYSTEM.md` §13.12).
 */
data class ProfileAccentColor(
    val id: Int,
    val lightPaletteColor: Int?,
    val darkPaletteColor: Int?,
)
