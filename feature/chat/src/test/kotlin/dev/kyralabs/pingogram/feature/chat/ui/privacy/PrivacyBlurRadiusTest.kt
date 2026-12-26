package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kyralabs.pingogram.core.domain.model.ChatAppearance
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The privacy screen's blur grows with the text it covers, from the theme's own sizes (FR-X25). */
@RunWith(RobolectricTestRunner::class)
class PrivacyBlurRadiusTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `blurs ordinary message text by the theme's radius`() {
        val measured = measure { MaterialTheme.chatStyle.messageText }

        assertDp(measured.base, measured.at100)
    }

    /** Readers who did not know the words read them through 6, 9 and 12 dp, and none through 16 dp. */
    @Test
    fun `the theme's radius is strong enough that the words are not read`() {
        val measured = measure { MaterialTheme.chatStyle.messageText }

        assertTrue("privacyScreenBlur is ${measured.base}", measured.base >= LEAST_UNREADABLE)
    }

    @Test
    fun `grows the blur of ordinary message text as it is drawn at 200 percent`() {
        val measured = measure { MaterialTheme.chatStyle.messageText }

        assertGrownAt200(measured)
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test
    fun `blurs a rich title more than ordinary text, in proportion to its size`() {
        val measured = measure { MaterialTheme.typography.titleLargeEmphasized }

        assertDp(measured.base * (measured.text.value / measured.reference.value), measured.at100)
        assertTrue(measured.radius100 > measured.base)
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test
    fun `grows the blur of a rich title as it is drawn at 200 percent`() {
        val measured = measure { MaterialTheme.typography.titleLargeEmphasized }

        assertGrownAt200(measured)
    }

    @Test
    fun `never blurs small text less than the theme's radius`() {
        val measured = measure { MaterialTheme.typography.labelSmall }

        assertTrue(measured.text.value < measured.reference.value)
        assertDp(measured.base, measured.at100)
    }

    @Test
    fun `grows the blur with the app's own text size`() {
        val measured = measure(textScale = LARGE_TEXT) { MaterialTheme.chatStyle.messageText }

        assertDp(measured.base * LARGE_TEXT, measured.at100)
    }

    @Test
    fun `covers nothing while the message is not hidden`() {
        val measured = measure(hidden = false) { MaterialTheme.chatStyle.messageText }

        assertNull(measured.at100)
        assertNull(measured.at200)
    }

    @Test
    fun `keeps the base radius for text without a size`() {
        val radius = privacyBlurRadius(BASE, TextUnit.Unspecified, REFERENCE, Density(1f, FONT_SCALE_200))

        assertDp(BASE, radius)
    }

    /** The cover's radius for [style] at font scales 100% and 200%, in the app's theme. */
    private fun measure(
        textScale: Float = ChatAppearance.DEFAULT_TEXT_SCALE,
        hidden: Boolean = true,
        style: @Composable () -> TextStyle,
    ): Measured {
        val measured = Measured()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false, chat = ChatAppearance(textScale = textScale)) {
                val text = style()
                measured.base = MaterialTheme.sizes.privacyScreenBlur
                measured.text = text.fontSize
                measured.reference = MaterialTheme.typography.bodyLarge.fontSize
                AtFontScale(1f, hidden) { measured.at100 = currentPrivacyCover(text)?.radius }
                AtFontScale(FONT_SCALE_200, hidden) {
                    measured.drawn200 = with(LocalDensity.current) { text.fontSize.toDp() }
                    measured.at200 = currentPrivacyCover(text)?.radius
                }
            }
        }
        composeRule.waitForIdle()
        return measured
    }

    @Composable
    private fun AtFontScale(
        fontScale: Float,
        hidden: Boolean,
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(
            LocalDensity provides Density(LocalDensity.current.density, fontScale),
            LocalPrivacyHidden provides hidden,
            content = content,
        )
    }

    /** At 200% the radius follows the size the text is drawn at, which Android scales by less than 2 above 14 sp. */
    private fun assertGrownAt200(measured: Measured) {
        assertDp(measured.base * (measured.drawn200.value / measured.reference.value), measured.at200)
        assertTrue(checkNotNull(measured.at200) >= measured.radius100 * LEAST_GROWTH_AT_200)
    }

    private fun assertDp(
        expected: Dp,
        actual: Dp?,
    ) {
        assertNotNull(actual)
        assertEquals(expected.value, checkNotNull(actual).value, TOLERANCE)
    }

    /** What [measure] read from the theme and the cover. */
    private class Measured {
        var base: Dp = Dp.Unspecified
        var text: TextUnit = TextUnit.Unspecified
        var reference: TextUnit = TextUnit.Unspecified
        var at100: Dp? = null
        var at200: Dp? = null
        var drawn200: Dp = Dp.Unspecified

        val radius100: Dp get() = checkNotNull(at100)
    }

    private companion object {
        const val TOLERANCE = 0.01f
        const val LARGE_TEXT = 1.5f
        const val LEAST_GROWTH_AT_200 = 1.5f
        val BASE = 6.dp
        val LEAST_UNREADABLE = 16.dp
        val REFERENCE = 16.sp
    }
}
