package dev.kyralabs.pingogram.core.ui.theme

import android.app.UiModeManager
import android.content.ComponentName
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.Contrast
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Proves that the variable axes of the type scale (`docs/DESIGN_SYSTEM.md` §3) reach the rendered glyphs, which
 * [PingogramTypographyTest] cannot: it reads the settings back, and the platform could still drop them. Each test
 * renders the same text with Robolectric's native graphics (the Skia, minikin and FreeType of the Android release it
 * runs) and compares the pixels of two renderings with each other, so nothing depends on goldens: a style must render
 * differently from a copy of it with one axis at the font's default, and exactly like a copy that changes nothing.
 * Black on white, so the sum of the darkness of all pixels ([Rendering.ink]) measures how heavy the text is.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class GoogleSansFlexRenderingTest {
    // Declares the activity to Robolectric, as ui-test-manifest would.
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var sample by mutableStateOf<(Typography) -> TextStyle>({ it.bodyLarge })
    private var sampleText by mutableStateOf(AnnotatedString(SAMPLE_TEXT))
    private var started = false

    @After
    fun resetBoldText() = setBoldTextAdjustment(0)

    @Test
    fun `every axis a style sets changes its glyphs`() {
        val typography = pingogramTypography()
        typography.styles().forEach { (name, style) ->
            val rendering = render { style }
            val font = style.fonts().first { it.weight == style.fontWeight && it.style == FontStyle.Normal }
            FontDefaults
                .filter { (tag, default) -> font.axis(tag) != default }
                .forEach { (tag, default) ->
                    val atDefault = render { style.withAxis(tag, default) }
                    val message = "$name with $tag ${font.axis(tag)} renders as with $tag $default"
                    assertFalse(message, rendering.looksLike(atDefault))
                }
        }
    }

    @Test
    fun `a copy with the same axis values renders identically`() {
        val style = pingogramTypography().titleMediumEmphasized
        val font = style.fonts().first()
        val rendering = render { style }

        FontDefaults.keys.forEach { tag ->
            assertTrue(tag, rendering.looksLike(render { style.withAxis(tag, font.axis(tag)) }))
        }
    }

    @Test
    fun `emphasized styles render heavier than their base styles`() {
        val styles = pingogramTypography().styles()

        styles.filterKeys { !it.endsWith("Emphasized") }.forEach { (name, base) ->
            val emphasized = styles.getValue("${name}Emphasized")
            assertTrue(name, render { emphasized }.ink > render { base }.ink)
        }
    }

    // The system's CJK font takes its weight from the typeface. Robolectric's only CJK font is the regular one, as a
    // phone's may be: the platform draws it bold for a typeface that declares 600 or more, and as it is for any below.
    @Test
    fun `text the font lacks is bolder in every emphasized style`() {
        val styles = pingogramTypography().styles()

        styles.filterKeys { !it.endsWith("Emphasized") }.forEach { (name, base) ->
            val emphasized = styles.getValue("${name}Emphasized")
            assertTrue(name, render(CJK_TEXT) { emphasized }.ink > render(CJK_TEXT) { base }.ink)
        }
    }

    @Test
    fun `a bold span of text the font lacks is bolder than the text around it`() {
        val typography = pingogramTypography()
        // The weight a message's bold text asks for (FormattedTextStyles).
        val bold = SpanStyle(fontWeight = typography.bodyLargeEmphasized.fontWeight)

        with(typography) { mapOf("bodyLarge" to bodyLarge, "bodyMedium" to bodyMedium, "bodySmall" to bodySmall) }
            .forEach { (name, style) ->
                val span = render(AnnotatedString(CJK_TEXT, bold)) { style }
                assertTrue(name, span.ink > render(CJK_TEXT) { style }.ink)
            }
    }

    @Test
    fun `after bodyLarge's bold font, titleMedium keeps its own weight for text the font lacks`() {
        // An optical size no style has, so that neither typeface is made yet. The system's font has no such axis.
        val (bold, title) = sameAxes(opticalSize = 16.5f)
        val boldText = render(CJK_TEXT) { bold }

        val titleText = render(CJK_TEXT) { title }

        assertTrue(titleText.looksLike(render(CJK_TEXT) { it.bodyLarge }))
        assertTrue(boldText.ink > titleText.ink)
    }

    @Test
    fun `after titleMedium's font, bodyLarge's bold text is still bold where the font lacks it`() {
        val (bold, title) = sameAxes(opticalSize = 15.5f)
        val titleText = render(CJK_TEXT) { title }

        val boldText = render(CJK_TEXT) { bold }

        assertTrue(boldText.ink > titleText.ink)
        assertTrue(titleText.looksLike(render(CJK_TEXT) { it.bodyLarge }))
    }

    // What an emphasized font asks of the system's fonts must not show in its own glyphs: no synthetic bold.
    @Test
    fun `every font draws its own glyphs as the font file alone does`() {
        pingogramTypography().styles().forEach { (name, style) ->
            style.fonts().map { it.weight }.distinct().forEach { weight ->
                val text = style.copy(fontWeight = weight)
                val alone = text.fontAlone(wght = weight.weight.toFloat())
                assertTrue("$name at ${weight.weight}", render { text }.looksLike(render { alone }))
            }
        }
    }

    @Test
    fun `italic is the font's own slant, never a synthesized one`() {
        val italic = pingogramTypography().bodyLarge.copy(fontStyle = FontStyle.Italic)
        val rendering = render { italic }

        assertFalse(rendering.looksLike(render { italic.withAxis("slnt", 0f) }))
        assertTrue(rendering.looksLike(render { italic.copy(fontSynthesis = FontSynthesis.None) }))
    }

    @Test
    fun `bold text in a regular style takes the emphasized font, never a synthesized bold`() {
        val bodyLarge = pingogramTypography().bodyLarge
        val emphasizedWeight = pingogramTypography().bodyLargeEmphasized.fontWeight

        assertTrue(
            render { bodyLarge.copy(fontWeight = FontWeight.Bold) }
                .looksLike(render { bodyLarge.copy(fontWeight = emphasizedWeight) }),
        )
    }

    // Android 12+'s "Bold text" setting. Compose adds the adjustment to the weight it asks the family for and to the
    // `wght` of the font it gets; PingogramTheme passes the adjustment on so that it applies once.
    @Test
    fun `with Bold text, the theme's styles are bolder by the adjustment once`() {
        setBoldTextAdjustment(BOLD_TEXT_ADJUSTMENT)
        val plain = pingogramTypography()

        assertTrue(render { it.bodyLarge }.looksLike(render { plain.bodyLarge.fontAlone(wght = 400f) }))
        assertTrue(render { it.titleMedium }.looksLike(render { plain.titleMedium.fontAlone(wght = 500f) }))
        val emphasized = plain.bodyLargeEmphasized.fontAlone(wght = 500f)
        assertTrue(render { it.bodyLargeEmphasized }.looksLike(render { emphasized }))
        // Read and unread chat titles stay apart (800 and 900).
        assertFalse(render { it.titleMedium }.looksLike(render { it.titleMediumEmphasized }))
    }

    // High contrast (the system's setting, which the theme follows on Android 14+) sets text at GRAD 25 (§10).
    @Test
    fun `with high contrast, the theme's styles render a grade heavier`() {
        shadowOf(composeRule.activity.getSystemService(UiModeManager::class.java)).setContrast(1f)
        val standard = pingogramTypography()

        val highContrast = render { it.bodyLarge }

        assertTrue(
            highContrast.looksLike(render { standard.bodyLarge.withAxis("GRAD", HIGH_CONTRAST_GRADE.toFloat()) }),
        )
        assertTrue(highContrast.ink > render { standard.bodyLarge }.ink)
    }

    @Test
    fun `high contrast's grade keeps every style's width, so no text reflows`() {
        val standard = pingogramTypography().styles()
        val highContrast = pingogramTypography(contrast = Contrast.High).styles()
        var widths = emptyMap<String, Pair<Int, Int>>()
        composeRule.setContent {
            val measurer = rememberTextMeasurer()
            widths =
                standard.mapValues { (name, style) ->
                    measurer.measure(SAMPLE_TEXT, style).size.width to
                        measurer.measure(SAMPLE_TEXT, highContrast.getValue(name)).size.width
                }
        }
        composeRule.waitForIdle()

        assertEquals(standard.keys, widths.keys)
        widths.forEach { (name, width) -> assertEquals(name, width.first, width.second) }
    }

    private class Rendering(
        val pixels: Bitmap,
    ) {
        val ink: Long by lazy {
            val colors = IntArray(pixels.width * pixels.height)
            pixels.getPixels(colors, 0, pixels.width, 0, 0, pixels.width, pixels.height)
            colors.sumOf { BLACK_ON_WHITE_MAX - (it and BLUE_CHANNEL).toLong() }
        }

        fun looksLike(other: Rendering) = pixels.sameAs(other.pixels)
    }

    /** [text] in the style [style] picks from the light theme's typography. */
    private fun render(
        text: String = SAMPLE_TEXT,
        style: (Typography) -> TextStyle,
    ): Rendering = render(AnnotatedString(text), style)

    private fun render(
        text: AnnotatedString,
        style: (Typography) -> TextStyle,
    ): Rendering {
        sample = style
        sampleText = text
        if (!started) {
            started = true
            composeRule.setContent {
                PingogramTheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                    Box(Modifier.size(400.dp, 80.dp).background(Color.White).testTag(SAMPLE_TAG)) {
                        Text(
                            text = sampleText,
                            color = Color.Black,
                            maxLines = 1,
                            softWrap = false,
                            style = sample(MaterialTheme.typography),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val pixels = composeRule.onNodeWithTag(SAMPLE_TAG).captureToImage().asAndroidBitmap()
        return Rendering(pixels)
    }

    /**
     * Sets the system's "Bold text" adjustment for the activity, which Compose reads to pick fonts, and for the
     * application, which it reads to load them. Before the first [render]: Compose reads it once per view.
     */
    private fun setBoldTextAdjustment(adjustment: Int) {
        val resources = listOf(RuntimeEnvironment.getApplication().resources, composeRule.activity.resources)
        resources.forEach { it.setFontWeightAdjustment(adjustment) }
    }

    /** `bodyLarge` in bold and `titleMedium`, whose fonts set the same axes, both at [opticalSize]. */
    private fun sameAxes(opticalSize: Float): Pair<TextStyle, TextStyle> {
        val typography = pingogramTypography()
        val bold = typography.bodyLarge.copy(fontWeight = FontWeight.Medium).withAxis("opsz", opticalSize)
        val title = typography.titleMedium.withAxis("opsz", opticalSize)
        val (boldAxes, titleAxes) =
            listOf(bold, title).map { style -> style.fonts().first { it.weight == style.fontWeight }.variationSettings }
        assertEquals(boldAxes, titleAxes)
        return bold to title
    }

    /** This style with [tag] set to [value] in every font of its family. */
    private fun TextStyle.withAxis(
        tag: String,
        value: Float,
    ): TextStyle {
        val fonts =
            fonts().map { font ->
                val settings =
                    font.variationSettings.settings.map {
                        if (it.axisName == tag) FontVariation.Setting(tag, value) else it
                    }
                val axes = FontVariation.Settings(*settings.toTypedArray())
                GoogleSansFlexFont(font.weight, font.style, axes, font.leastFallbackWeight)
            }
        return copy(fontFamily = FontFamily(fonts))
    }

    /**
     * The upright font of this style alone, at `wght` [wght] and without synthesis, so the family has nothing to match,
     * loaded the way Compose loads a font resource rather than through [GoogleSansFlexTypefaces]. Registered at weight
     * 1, which no family of the type scale uses: Compose's typeface cache, which outlives each test, then never hands
     * back a typeface that was loaded without the Bold text adjustment.
     */
    private fun TextStyle.fontAlone(wght: Float): TextStyle {
        val font = withAxis("wght", wght).fonts().first { it.weight == fontWeight && it.style == FontStyle.Normal }
        return copy(
            fontFamily =
                FontFamily(
                    Font(
                        R.font.google_sans_flex,
                        FontWeight(1),
                        font.style,
                        variationSettings = font.variationSettings,
                    ),
                ),
            fontSynthesis = FontSynthesis.None,
        )
    }

    private fun GoogleSansFlexFont.axis(tag: String): Float =
        variationSettings.settings
            .single { it.axisName == tag }
            .toVariationValue(null)

    private companion object {
        // Round and straight strokes, descenders and figures.
        const val SAMPLE_TEXT = "Ping 12:45"
        const val SAMPLE_TAG = "sample"

        // Text Google Sans Flex has no glyphs for, drawn in the system's fallback font.
        const val CJK_TEXT = "你好世界"
        const val BOLD_TEXT_ADJUSTMENT = 300
        const val BLACK_ON_WHITE_MAX = 255L
        const val BLUE_CHANNEL = 0xFF

        /** The default of each axis of google_sans_flex.ttf (its fvar table): how it renders without a setting. */
        val FontDefaults =
            mapOf("opsz" to 18f, "wdth" to 100f, "wght" to 400f, "GRAD" to 0f, "ROND" to 0f, "slnt" to 0f)
    }
}

/** Sets the system's "Bold text" adjustment in these resources. */
@Suppress("DEPRECATION") // Robolectric applies configuration changes to existing resources only this way.
internal fun Resources.setFontWeightAdjustment(adjustment: Int) {
    val configuration = Configuration(configuration).apply { fontWeightAdjustment = adjustment }
    updateConfiguration(configuration, displayMetrics)
}

/** The fonts of this style's family: its own weight's, and its bold one's if it is not emphasized. */
internal fun TextStyle.fonts(): List<GoogleSansFlexFont> =
    (fontFamily as FontListFontFamily).fonts.map { it as GoogleSansFlexFont }
