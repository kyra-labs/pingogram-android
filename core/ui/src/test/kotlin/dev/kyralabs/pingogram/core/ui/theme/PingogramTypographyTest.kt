package dev.kyralabs.pingogram.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import dev.kyralabs.pingogram.core.domain.model.Contrast
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource

/** Checks the type scale against `docs/DESIGN_SYSTEM.md` §3 by reading back each style's font settings. */
class PingogramTypographyTest {
    @Test
    fun `defines all 30 styles in Google Sans Flex`() {
        val styles = pingogramTypography().styles()

        assertEquals(30, styles.size)
        styles.forEach { (name, style) ->
            assertTrue(style.fonts().all { it is GoogleSansFlexFont }, name)
        }
    }

    @Test
    fun `optical size equals the font size of every style`() {
        pingogramTypography().styles().forEach { (name, style) ->
            style.fonts().forEach { assertEquals(style.fontSize.value, it.axis("opsz"), name) }
        }
    }

    @ParameterizedTest
    @EnumSource(Contrast::class, names = ["Standard", "Medium"])
    fun `grade is 0 in every style at standard and medium contrast`(contrast: Contrast) {
        pingogramTypography(contrast = contrast).styles().forEach { (name, style) ->
            style.fonts().forEach { assertEquals(0f, it.axis("GRAD"), name) }
        }
    }

    @Test
    fun `high contrast sets every style at grade 25 and changes nothing else`() {
        val standard = pingogramTypography().styles()

        pingogramTypography(contrast = Contrast.High).styles().forEach { (name, style) ->
            val expected = standard.getValue(name)
            assertEquals(expected.copy(fontFamily = null), style.copy(fontFamily = null), name)
            assertEquals(
                expected.fonts().map { it.axes() + ("GRAD" to 25f) },
                style.fonts().map { it.axes() },
                name,
            )
        }
    }

    @Test
    fun `emphasized styles are rounded, base styles are not`() {
        pingogramTypography().styles().forEach { (name, style) ->
            val expected = if (name.isEmphasized()) 100f else 0f
            style.fonts().forEach { assertEquals(expected, it.axis("ROND"), name) }
        }
    }

    @Test
    fun `base styles have the Material 3 token weights, emphasized ones Bold from 14 sp or else 100 heavier`() {
        val tokens = Typography().styles()
        val styles = pingogramTypography().styles()
        val bold = setOf("titleMediumEmphasized", "titleSmallEmphasized", "labelLargeEmphasized")

        styles.forEach { (name, style) ->
            val base = tokens.getValue(name.removeSuffix("Emphasized")).fontWeight!!.weight
            val expected =
                when {
                    name in bold -> 700
                    name.isEmphasized() -> base + 100
                    else -> base
                }
            assertEquals(expected, style.fontWeight?.weight, name)
            assertTrue(
                style.fonts().any { it.weight.weight == expected && it.axis("wght") == expected.toFloat() },
                name,
            )
        }
    }

    @ParameterizedTest
    @ValueSource(ints = [0, BOLD_TEXT])
    fun `every font is registered at its wght plus the Bold text adjustment`(adjustment: Int) {
        pingogramTypography(adjustment).styles().forEach { (name, style) ->
            style.fonts().forEach {
                assertEquals(minOf(it.axis("wght").toInt() + adjustment, 1000), it.weight.weight, name)
            }
        }
    }

    // Compose asks the family for the style's weight plus the adjustment, and adds the adjustment to that font's wght.
    @ParameterizedTest
    @ValueSource(ints = [0, BOLD_TEXT])
    fun `the font a style asks for has the style's own wght, with or without Bold text`(adjustment: Int) {
        pingogramTypography(adjustment).styles().forEach { (name, style) ->
            val weight = style.fontWeight!!.weight
            val requested = minOf(weight + adjustment, 1000)
            val font = style.fonts().single { it.weight.weight == requested && it.style == FontStyle.Normal }
            assertEquals(weight.toFloat(), font.axis("wght"), name)
        }
    }

    @Test
    fun `each weight has an upright font and a true italic font with slant -10`() {
        pingogramTypography().styles().forEach { (name, style) ->
            style.fonts().groupBy { it.weight }.forEach { (weight, fonts) ->
                val upright = fonts.single { it.style == FontStyle.Normal }
                val italic = fonts.single { it.style == FontStyle.Italic }
                assertEquals(0f, upright.axis("slnt"), "$name $weight")
                assertEquals(-10f, italic.axis("slnt"), "$name $weight")
            }
        }
    }

    @Test
    fun `every style is normal width, and labelSmall has tabular figures`() {
        pingogramTypography().styles().forEach { (name, style) ->
            style.fonts().forEach { assertEquals(100f, it.axis("wdth"), name) }
            assertEquals(if (name.startsWith("labelSmall")) "tnum" else null, style.fontFeatureSettings, name)
        }
    }

    @Test
    fun `no style synthesizes a weight or slant`() {
        pingogramTypography().styles().forEach { (name, style) ->
            assertEquals(FontSynthesis.None, style.fontSynthesis, name)
        }
    }

    @Test
    fun `line height is centered and font padding is off`() {
        val centered = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

        pingogramTypography().styles().forEach { (name, style) ->
            assertEquals(centered, style.lineHeightStyle, name)
            assertFalse(style.platformStyle?.paragraphStyle?.includeFontPadding ?: true, name)
        }
    }

    @Test
    fun `keeps the Material 3 token sizes and line heights`() {
        val tokens = Typography().styles()

        pingogramTypography().styles().forEach { (name, style) ->
            val token = tokens.getValue(name)
            assertEquals(token.fontSize, style.fontSize, name)
            assertEquals(token.lineHeight, style.lineHeight, name)
        }
    }

    // Google's tracking for Google Sans Flex (Android's SystemUI type scale), not the Material tokens' Roboto tracking.
    @Test
    fun `tracks only the smallest styles, by 0_1 sp`() {
        val tracked = setOf("bodySmall", "labelMedium", "labelSmall")

        pingogramTypography().styles().forEach { (name, style) ->
            val expected = if (name.removeSuffix("Emphasized") in tracked) 0.1.sp else 0.sp
            assertEquals(expected, style.letterSpacing, name)
        }
    }

    @Test
    fun `Google Sans Flex's tracking is the default typography itself`() {
        assertSame(pingogramTypography(), pingogramTypography(tracking = Tracking.GoogleSansFlex))
    }

    // For scripts Google Sans Flex does not draw (docs/DESIGN_SYSTEM.md §3.2): the system font, Material's tracking.
    @ParameterizedTest
    @EnumSource(Contrast::class)
    fun `Material's tracking takes each style's token letter spacing and changes nothing else`(contrast: Contrast) {
        val tokens = Typography().styles()
        val googleSansFlex = pingogramTypography(contrast = contrast).styles()

        pingogramTypography(contrast = contrast, tracking = Tracking.Material).styles().forEach { (name, style) ->
            val expected = googleSansFlex.getValue(name)
            assertEquals(tokens.getValue(name.removeSuffix("Emphasized")).letterSpacing, style.letterSpacing, name)
            assertEquals(
                expected.copy(fontFamily = null, letterSpacing = 0.sp),
                style.copy(fontFamily = null, letterSpacing = 0.sp),
                name,
            )
            assertEquals(expected.fonts().map { it.axes() }, style.fonts().map { it.axes() }, name)
        }
    }

    @Test
    fun `builds Material's tracking once, apart from Google Sans Flex's`() {
        val material = pingogramTypography(tracking = Tracking.Material)

        assertSame(material, pingogramTypography(tracking = Tracking.Material))
        assertFalse(material === pingogramTypography())
    }

    @Test
    fun `builds the typography once per Bold text adjustment and grade`() {
        assertSame(pingogramTypography(), pingogramTypography())
        assertSame(pingogramTypography(BOLD_TEXT), pingogramTypography(BOLD_TEXT))
        assertSame(pingogramTypography(contrast = Contrast.High), pingogramTypography(contrast = Contrast.High))
        // Medium contrast changes only colors, so it shares the standard typography.
        assertSame(pingogramTypography(), pingogramTypography(contrast = Contrast.Medium))
    }

    @Test
    fun `Bold text keeps the styles' weights and axes`() {
        val plain = pingogramTypography().styles()

        pingogramTypography(BOLD_TEXT).styles().forEach { (name, style) ->
            val expected = plain.getValue(name)
            assertEquals(expected.fontWeight, style.fontWeight, name)
            assertEquals(expected.fonts().map { it.axes() }, style.fonts().map { it.axes() }, name)
        }
    }

    private fun TextStyle.fonts(): List<Font> = (fontFamily as FontListFontFamily).fonts

    private fun Font.axis(tag: String): Float =
        (this as GoogleSansFlexFont)
            .variationSettings.settings
            .single { it.axisName == tag }
            .toVariationValue(null)

    private fun Font.axes(): Map<String, Float> =
        (this as GoogleSansFlexFont).variationSettings.settings.associate { it.axisName to it.toVariationValue(null) }

    private fun String.isEmphasized() = endsWith("Emphasized")

    private companion object {
        /** Android's "Bold text" setting: `Configuration.fontWeightAdjustment` while it is on. */
        const val BOLD_TEXT = 300
    }
}
