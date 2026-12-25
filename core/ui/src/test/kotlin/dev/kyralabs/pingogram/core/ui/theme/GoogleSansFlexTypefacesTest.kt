package dev.kyralabs.pingogram.core.ui.theme

import android.graphics.Typeface
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The typefaces of the type scale outlive Compose's typeface caches ([GoogleSansFlexTypefaces]), which keep 16 entries
 * each for the whole process: a font loaded again after an eviction must not become another typeface, which the
 * platform would shape and rasterize text for from scratch. That the typefaces render the variation settings, Bold
 * text included, as Compose's own loading of the font does is [GoogleSansFlexRenderingTest]'s. Also the weight each
 * typeface declares, which the system's fallback fonts follow, and that all of them are made at start.
 */
@RunWith(RobolectricTestRunner::class)
class GoogleSansFlexTypefacesTest {
    private val application = RuntimeEnvironment.getApplication()
    private val resolver = createFontFamilyResolver(application)
    private val styles = pingogramTypography().styles().values

    @After
    fun resetBoldText() = application.resources.setFontWeightAdjustment(0)

    @Test
    fun `every style gets its typeface back after Compose's caches moved on to other styles`() {
        // 60 requests, upright and italic for each style: well past what Compose keeps.
        val first = resolveAll()
        val second = resolveAll()

        first.zip(second).forEach { (before, after) -> assertSame(before, after) }
    }

    // From 600 up the platform draws a fallback font that has no bold of its own bold.
    @Test
    fun `emphasized fonts declare at least 600 to the fallback fonts, all others their own weight`() {
        with(pingogramTypography()) {
            assertEquals(listOf(400, 600), bodyLarge.declaredWeights())
            assertEquals(listOf(600), bodyLargeEmphasized.declaredWeights())
            assertEquals(listOf(600), headlineLargeEmphasized.declaredWeights())
            assertEquals(listOf(500, 700), titleMedium.declaredWeights())
            assertEquals(listOf(500, 600), labelMedium.declaredWeights())
        }
    }

    @Test
    fun `with Bold text, every font declares its own weight and the adjustment once`() {
        application.resources.setFontWeightAdjustment(BOLD_TEXT)

        with(pingogramTypography(BOLD_TEXT)) {
            assertEquals(listOf(700, 800), bodyLarge.declaredWeights())
            assertEquals(listOf(800), bodyLargeEmphasized.declaredWeights())
            assertEquals(listOf(800, 1000), titleMedium.declaredWeights())
        }
    }

    @Test
    fun `fonts that ask the fallback fonts for other weights are not equal`() {
        val bold = pingogramTypography().bodyLarge.fonts().first { it.weight == FontWeight.Medium }
        val title = pingogramTypography().titleMedium.fonts().first { it.weight == FontWeight.Medium }

        assertEquals(bold.variationSettings, title.variationSettings)
        assertNotEquals(bold, title)
    }

    @Test
    fun `the first text finds every upright typeface made at start`() {
        // An adjustment no other test sets, so none of its typefaces is made yet.
        application.resources.setFontWeightAdjustment(UNUSED_ADJUSTMENT)
        val before = GoogleSansFlexTypefaces.made

        warmUpGoogleSansFlex(application)

        val warmed = GoogleSansFlexTypefaces.made
        val firstText = createFontFamilyResolver(application)
        pingogramTypography(UNUSED_ADJUSTMENT).styles().values.forEach { style ->
            listOf(style.fontWeight, FontWeight.Bold).forEach { weight ->
                firstText.resolve(style.fontFamily, checkNotNull(weight), FontStyle.Normal).value
            }
        }
        assertTrue(warmed > before)
        assertEquals(warmed, GoogleSansFlexTypefaces.made)
    }

    /** What the typefaces of this style's upright fonts declare, its own weight's first. */
    private fun TextStyle.declaredWeights(): List<Int> =
        fonts().filter { it.style == FontStyle.Normal }.map {
            GoogleSansFlexTypefaces.loadBlocking(application, it).weight
        }

    private fun resolveAll(): List<Typeface> =
        styles.flatMap { style ->
            listOf(FontStyle.Normal, FontStyle.Italic).map { fontStyle ->
                resolver.resolve(style.fontFamily, checkNotNull(style.fontWeight), fontStyle).value as Typeface
            }
        }

    private companion object {
        /** Android's "Bold text" setting: `Configuration.fontWeightAdjustment` while it is on. */
        const val BOLD_TEXT = 300
        const val UNUSED_ADJUSTMENT = 10
    }
}
