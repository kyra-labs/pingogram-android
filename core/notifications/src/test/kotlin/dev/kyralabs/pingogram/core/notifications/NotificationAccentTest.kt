package dev.kyralabs.pingogram.core.notifications

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import dev.kyralabs.pingogram.core.domain.model.Contrast
import dev.kyralabs.pingogram.core.domain.model.ThemePalette
import dev.kyralabs.pingogram.core.ui.theme.themeColorScheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The notification accent follows the system's night mode, as a notification has no theme of its own. */
@RunWith(RobolectricTestRunner::class)
class NotificationAccentTest {
    private fun accent(): Int = ContextCompat.getColor(RuntimeEnvironment.getApplication(), R.color.notification_accent)

    @Test
    fun `by day the accent is the brand seed`() {
        assertEquals(Color(0xFF2563EB).toArgb(), accent())
    }

    @Test
    @Config(qualifiers = "night")
    fun `at night the accent is the Pingogram theme's dark primary`() {
        val primary = themeColorScheme(ThemePalette.Pingogram, dark = true, Contrast.Standard).primary
        assertEquals(primary.toArgb(), accent())
    }
}
