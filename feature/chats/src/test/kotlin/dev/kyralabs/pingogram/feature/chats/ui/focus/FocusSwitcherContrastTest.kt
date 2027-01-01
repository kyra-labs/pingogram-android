package dev.kyralabs.pingogram.feature.chats.ui.focus

import android.app.UiModeManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.Contrast
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.domain.model.ThemePalette
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.ui.COMPACT
import dev.kyralabs.pingogram.feature.chats.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.max
import kotlin.math.min

/** The radio button of the Focus switcher's chosen row, in every color theme, light and dark, at every contrast. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = COMPACT)
class FocusSwitcherContrastTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var look by mutableStateOf(Look(ThemePalette.Pingogram, ThemeMode.Light, Contrast.Standard))
    private lateinit var scheme: ColorScheme

    @Test
    fun `the chosen row's radio button has at least 3 to 1 on its row, in the color of the row's text`() {
        showSwitcher()

        val wrong =
            looks().mapNotNull { next ->
                setSystemContrast(next.contrast)
                look = next
                composeRule.waitForIdle()
                val (row, button) = chosenRow()
                assertEquals("$next: the row", scheme.primaryContainer, row)
                val ratio = contrastRatio(button, row)
                "$next: $ratio".takeIf { ratio < MIN_CONTRAST || button != scheme.onPrimaryContainer }
            }

        assertEquals(emptyList<String>(), wrong)
    }

    private fun looks(): List<Look> =
        ThemePalette.entries.flatMap { palette ->
            listOf(ThemeMode.Light, ThemeMode.Dark).flatMap { mode ->
                Contrast.entries.map { Look(palette, mode, it) }
            }
        }

    private fun showSwitcher() =
        composeRule.setContent {
            key(look) {
                PingogramTheme(look.mode, dynamicColor = false, palette = look.palette) {
                    scheme = MaterialTheme.colorScheme
                    FocusSwitcherContent(FocusPreviewData.off, onEvent = {}, onManage = {})
                }
            }
        }

    /** Android 14 and later: the theme follows the system's contrast. */
    private fun setSystemContrast(contrast: Contrast) {
        val uiModeManager = RuntimeEnvironment.getApplication().getSystemService(UiModeManager::class.java)
        shadowOf(uiModeManager).setContrast(contrast.ordinal / 2f)
    }

    /** The chosen row's container and its radio button's color: what stands out most at the row's end. */
    private fun chosenRow(): Pair<Color, Color> {
        val pixels = composeRule.onNodeWithText("Off").captureToImage().toPixelMap()
        val end = with(composeRule.density) { ROW_END.roundToPx() }
        val row = pixels[pixels.width - end, pixels.height / 2]
        val colors =
            (pixels.width - end until pixels.width - end / 4).flatMap { x ->
                (pixels.height / 4 until pixels.height * 3 / 4).map { y -> pixels[x, y] }
            }
        return row to colors.distinct().maxBy { contrastRatio(it, row) }
    }

    private fun contrastRatio(
        first: Color,
        second: Color,
    ): Float {
        val lighter = max(first.luminance(), second.luminance())
        val darker = min(first.luminance(), second.luminance())
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    private data class Look(
        val palette: ThemePalette,
        val mode: ThemeMode,
        val contrast: Contrast,
    )

    private companion object {
        /** What a control needs on what it stands on (WCAG 2.2, 1.4.11). */
        const val MIN_CONTRAST = 3f

        /** The row's end that holds only the radio button: its 24 dp, the padding after it and some before it. */
        val ROW_END = 48.dp
    }
}
