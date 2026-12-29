package dev.kyralabs.pingogram.feature.settings.ui.foldertabs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.settingsPageColor
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The drawn chat list alone and narrow, with long folder names: tabs that do not fit fade at the bar's end. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class FolderTabsSampleScreenshotTest {
    private val state =
        FolderTabsSampleState(
            folders =
                persistentListOf(
                    SampleFolder("Reading club", "Study"),
                    SampleFolder("Neighbourhood", "Home"),
                    SampleFolder("Weekend football", "Sport"),
                ),
        )

    @Test
    fun overflowLight() = capture("overflowLight", ThemeMode.Light, state)

    @Test
    fun overflowRtl() = capture("overflowRtl", ThemeMode.Light, state, LayoutDirection.Rtl)

    @Test
    fun overflowIconsAndNamesDark() =
        capture("overflowIconsAndNamesDark", ThemeMode.Dark, state.copy(style = FolderTabStyle.IconAndText))

    // Without "Edit folders" the tabs reach into the bar's round end, and are cut and faded along it.
    @Test
    fun overflowNoEditLight() = capture("overflowNoEditLight", ThemeMode.Light, state.copy(editButton = false))

    @Test
    fun overflowNoEditDark() = capture("overflowNoEditDark", ThemeMode.Dark, state.copy(editButton = false))

    @Test
    fun overflowNoEditRtl() =
        capture("overflowNoEditRtl", ThemeMode.Light, state.copy(editButton = false), LayoutDirection.Rtl)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        themeMode: ThemeMode,
        sample: FolderTabsSampleState,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) = captureRoboImage("src/test/snapshots/${javaClass.name}.$name.png") {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            PingogramTheme(themeMode = themeMode, dynamicColor = false) {
                Box(Modifier.background(settingsPageColor()).padding(MaterialTheme.spacing.large)) {
                    FolderTabsSample(sample, Modifier.width(NARROW))
                }
            }
        }
    }
}

private val NARROW = 280.dp
