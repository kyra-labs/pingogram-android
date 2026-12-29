package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.ui.theme.composerBarColor
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.max
import kotlin.math.min

/**
 * The time on the waiting button is information, so it has to be readable: [sendWaitColors]' content against its
 * container as it lies on the composer's bar, at least WCAG's 4.5 : 1 for small text in every theme.
 */
@RunWith(RobolectricTestRunner::class)
class SendWaitContrastTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the time is readable in the light theme`() = assertReadable(ScreenshotVariant.Light)

    @Test
    fun `the time is readable in the dark theme`() = assertReadable(ScreenshotVariant.Dark)

    @Test
    fun `the time is readable in the AMOLED theme`() = assertReadable(ScreenshotVariant.Amoled)

    @Test
    fun `the time is readable with high contrast`() = assertReadable(ScreenshotVariant.HighContrast)

    private fun assertReadable(variant: ScreenshotVariant) {
        var content = Color.Unspecified
        var container = Color.Unspecified
        var bar = Color.Unspecified
        var onSurfaceVariant = Color.Unspecified
        composeRule.setContent {
            ScreenshotTheme(variant) {
                val colors = sendWaitColors()
                content = colors.contentColor
                container = colors.containerColor
                bar = composerBarColor()
                onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
            }
        }
        composeRule.waitForIdle()

        assertEquals(onSurfaceVariant, content)
        val ratio = contrast(content, container.compositeOver(bar))
        assertTrue("$variant: $ratio : 1, less than $MINIMUM : 1", ratio >= MINIMUM)
    }

    private fun contrast(
        first: Color,
        second: Color,
    ): Float {
        val a = first.luminance()
        val b = second.luminance()
        return (max(a, b) + FLARE) / (min(a, b) + FLARE)
    }

    private companion object {
        const val MINIMUM = 4.5f
        const val FLARE = 0.05f
    }
}
