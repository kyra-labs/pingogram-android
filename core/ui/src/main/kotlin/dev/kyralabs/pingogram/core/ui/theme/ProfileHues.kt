package dev.kyralabs.pingogram.core.ui.theme

import dev.kyralabs.pingogram.core.domain.model.ProfileAccentColor
import dev.kyralabs.pingogram.core.ui.theme.mcu.Hct
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.toImmutableMap
import kotlin.math.abs

/**
 * The sender hue ([SenderHues], `docs/DESIGN_SYSTEM.md` §13.6) each of Telegram's profile [colors] is drawn in
 * (§13.12): the one nearest the HCT hue of its light palette's first color (its dark one's without), never Telegram's
 * own color, so a color Telegram adds later lands on the hue it looks like. Keyed by the color's id; a color without a
 * palette is left out. Built once per list of colors, never per frame.
 */
fun profileHueIndices(colors: List<ProfileAccentColor>): ImmutableMap<Int, Int> =
    colors
        .mapNotNull { color ->
            (color.lightPaletteColor ?: color.darkPaletteColor)?.let { rgb -> color.id to nearestSenderHue(rgb) }
        }.toMap()
        .toImmutableMap()

/** The sender hue whose HCT hue is nearest that of the 24-bit RGB color [rgb], around the hue circle. */
internal fun nearestSenderHue(rgb: Int): Int {
    val hue = Hct.fromInt(OPAQUE or rgb).hue
    return SENDER_HUE_ANGLES.indices.minBy { index -> hueDistance(hue, SENDER_HUE_ANGLES[index]) }
}

/** The angle between hues [a] and [b] in degrees, the short way around: 0 to 180. */
internal fun hueDistance(
    a: Double,
    b: Double,
): Double {
    val difference = abs(a - b).mod(FULL_TURN)
    return minOf(difference, FULL_TURN - difference)
}

/** Each sender hue's HCT hue, from its light ink (one tone of the hue `tools/theme` generates it from). */
private val SENDER_HUE_ANGLES: DoubleArray by lazy {
    DoubleArray(SenderHues.COUNT) { index -> Hct.fromInt(SenderHueArgb[index * HUE_VALUES + LIGHT_INK].toInt()).hue }
}

// SenderHueArgb's layout: eight values per hue, the light ink fourth.
private const val HUE_VALUES = 8
private const val LIGHT_INK = 3
private const val OPAQUE = 0xFF shl 24
private const val FULL_TURN = 360.0
