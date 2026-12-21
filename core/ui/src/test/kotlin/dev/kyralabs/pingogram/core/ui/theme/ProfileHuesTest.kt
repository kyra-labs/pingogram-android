package dev.kyralabs.pingogram.core.ui.theme

import dev.kyralabs.pingogram.core.domain.model.ProfileAccentColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Telegram's profile colors in the sender hue nearest them (`docs/DESIGN_SYSTEM.md` §13.12). */
class ProfileHuesTest {
    @Test
    fun `each sender hue's own colors land on that hue, in light and dark`() {
        for (index in 0 until SenderHues.COUNT) {
            for (value in 0 until HUE_VALUES) {
                val rgb = SenderHueArgb[index * HUE_VALUES + value].toInt() and RGB
                assertEquals(index, nearestSenderHue(rgb), "hue $index value $value")
            }
        }
    }

    @Test
    fun `the seeds tools theme generates the hues from land on their own hue`() {
        // tools/theme's order: red, orange, violet, green, teal, blue, pink, gold.
        val seeds = listOf(0xFF8C7A, 0xFFB77C, 0xD7B5FF, 0x7EE08A, 0x5EE0CC, 0x8CC8FF, 0xFFAFD7, 0xFFD25E)
        assertEquals((0 until SenderHues.COUNT).toList(), seeds.map(::nearestSenderHue))
    }

    @Test
    fun `a color lands on the hue it looks like, not on its id`() {
        val colors =
            listOf(
                ProfileAccentColor(id = 0, lightPaletteColor = 0x1565C0, darkPaletteColor = 0x90CAF9),
                ProfileAccentColor(id = 5, lightPaletteColor = 0xC62828, darkPaletteColor = 0xEF9A9A),
                ProfileAccentColor(id = 21, lightPaletteColor = 0x2E7D32, darkPaletteColor = 0xA5D6A7),
            )
        assertEquals(mapOf(0 to BLUE, 5 to RED, 21 to GREEN), profileHueIndices(colors))
    }

    @Test
    fun `hues are compared the short way around the circle`() {
        assertEquals(10.0, hueDistance(355.0, 5.0), 1e-9)
        assertEquals(10.0, hueDistance(5.0, 355.0), 1e-9)
        assertEquals(180.0, hueDistance(0.0, 180.0), 1e-9)
    }

    @Test
    fun `a color without a light palette takes its dark one's hue, and one without either is left out`() {
        val colors =
            listOf(
                ProfileAccentColor(id = 1, lightPaletteColor = null, darkPaletteColor = 0x90CAF9),
                ProfileAccentColor(id = 2, lightPaletteColor = null, darkPaletteColor = null),
            )
        assertEquals(mapOf(1 to BLUE), profileHueIndices(colors))
    }

    @Test
    fun `light and dark palette colors of one hue land on the same hue`() {
        val pairs = listOf(0xC62828 to 0xEF9A9A, 0x2E7D32 to 0xA5D6A7, 0x1565C0 to 0x90CAF9, 0x6A1B9A to 0xCE93D8)
        for ((light, dark) in pairs) {
            assertEquals(nearestSenderHue(light), nearestSenderHue(dark), "%06X / %06X".format(light, dark))
        }
    }

    private companion object {
        const val HUE_VALUES = 8
        const val RGB = 0xFFFFFF
        const val RED = 0
        const val GREEN = 3
        const val BLUE = 5
    }
}
