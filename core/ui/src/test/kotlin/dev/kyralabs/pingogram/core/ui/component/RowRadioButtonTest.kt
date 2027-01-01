package dev.kyralabs.pingogram.core.ui.component

import android.app.UiModeManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.kyralabs.pingogram.core.domain.model.Contrast
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/** The color [RowRadioButton] has on its chosen row, in light and dark at every contrast level. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RowRadioButtonTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var look by mutableStateOf(ThemeMode.Light to Contrast.Standard)
    private lateinit var scheme: ColorScheme

    @Test
    fun `it stands out as the row's text does in light high contrast, and is primary in every other theme`() {
        setRow()
        for (mode in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            for (contrast in Contrast.entries) {
                setSystemContrast(contrast)
                look = mode to contrast
                composeRule.waitForIdle()

                val isLightHigh = mode == ThemeMode.Light && contrast == Contrast.High
                val expected = if (isLightHigh) scheme.onSecondaryContainer else scheme.primary
                assertEquals("$mode $contrast", expected, dot())
            }
        }
    }

    private fun setRow() =
        composeRule.setContent {
            key(look) {
                PingogramTheme(look.first, dynamicColor = false) {
                    scheme = MaterialTheme.colorScheme
                    SegmentedListItem(
                        selected = true,
                        onClick = {},
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                        leadingContent = { Box(Modifier.testTag(BUTTON)) { RowRadioButton(selected = true) } },
                    ) { Text("6 months") }
                }
            }
        }

    /** Android 14 and later: the theme follows the system's contrast. */
    private fun setSystemContrast(contrast: Contrast) {
        val uiModeManager = RuntimeEnvironment.getApplication().getSystemService(UiModeManager::class.java)
        shadowOf(uiModeManager).setContrast(contrast.ordinal / 2f)
    }

    /** The color in the middle of the radio button, its dot. */
    private fun dot(): Color {
        val pixels = composeRule.onNodeWithTag(BUTTON, useUnmergedTree = true).captureToImage().toPixelMap()
        return pixels[pixels.width / 2, pixels.height / 2]
    }

    private companion object {
        const val BUTTON = "button"
    }
}
