package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.spacing
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of [CoveringPanes] halfway through a back gesture (`docs/DESIGN_SYSTEM.md` §5, "Predictive back"): the
 * conversation, scaled with the gesture, over the chat list below, in light and dark.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class CoveringPanesBackScreenshotTest {
    @Test
    fun halfwayLight() = capture(ThemeMode.Light)

    @Test
    fun halfwayDark() = capture(ThemeMode.Dark)

    private fun capture(themeMode: ThemeMode) {
        val state = CoveringPanesState(covering = true)
        state.startBack()
        state.seekBack(HALFWAY)
        captureRoboImage {
            PingogramTheme(themeMode = themeMode, dynamicColor = false) {
                CoveringPanes(
                    state = state,
                    below = { Lines("Chat", MaterialTheme.colorScheme.surface) },
                    cover = { Lines("Message", MaterialTheme.colorScheme.surfaceContainer) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    /** A page of numbered lines on [color], so text showing through the cover is easy to see. */
    @Composable
    private fun Lines(
        label: String,
        color: Color,
    ) {
        Surface(color = color, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(MaterialTheme.spacing.large),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.large),
            ) {
                repeat(LINES) { Text("$label ${it + 1}", style = MaterialTheme.typography.titleLarge) }
            }
        }
    }

    private companion object {
        const val HALFWAY = 0.5f
        const val LINES = 16
    }
}
