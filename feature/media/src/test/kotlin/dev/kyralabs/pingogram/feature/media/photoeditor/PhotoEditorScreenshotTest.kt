package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.core.domain.model.Contrast
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.ui.COMPACT
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the photo editor (`docs/adr/0054-photo-editor.md` §7, `docs/TESTING.md`): cropping in light, dark, AMOLED,
 * high contrast, right to left, 200% font, landscape and a 700 dp window; turned and flipped with a fixed ratio, the
 * drawing mode's cropped photo, with lines on it in every theme, at 200% font, in landscape and right to left, with the
 * red marker chosen and with the eraser, and the lines on the photo turned and flipped; opening, the photo gone or
 * unreadable, and the discard question. Brand colours; the photo is a gradient of the theme's colours with a block in
 * its top left quarter.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PhotoEditorScreenshotTest {
    @Test
    fun croppingLight() = capture(PhotoEditorPreviewData.cropping)

    @Test
    fun croppingDark() = capture(PhotoEditorPreviewData.cropping, ThemeMode.Dark)

    @Test
    fun croppingAmoled() = capture(PhotoEditorPreviewData.cropping, ThemeMode.Dark, amoled = true)

    @Test
    fun croppingHighContrast() = capture(PhotoEditorPreviewData.cropping, contrast = Contrast.High)

    @Test
    fun croppingRtl() = capture(PhotoEditorPreviewData.cropping, layoutDirection = LayoutDirection.Rtl)

    @Test
    @Config(fontScale = 2f)
    fun croppingFontScale200() = capture(PhotoEditorPreviewData.cropping)

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun croppingLandscape() = capture(PhotoEditorPreviewData.cropping)

    @Test
    @Config(qualifiers = "w700dp-h891dp-xxhdpi")
    fun croppingMedium() = capture(PhotoEditorPreviewData.cropping)

    @Test
    fun turnedLight() = capture(PhotoEditorPreviewData.turned)

    @Test
    fun turnedDark() = capture(PhotoEditorPreviewData.turned, ThemeMode.Dark)

    @Test
    fun drawingLight() = capture(PhotoEditorPreviewData.drawing)

    @Test
    fun drawnLight() = capture(PhotoEditorPreviewData.drawn)

    @Test
    fun drawnDark() = capture(PhotoEditorPreviewData.drawn, ThemeMode.Dark)

    @Test
    fun drawnAmoled() = capture(PhotoEditorPreviewData.drawn, ThemeMode.Dark, amoled = true)

    @Test
    fun drawnHighContrast() = capture(PhotoEditorPreviewData.drawn, contrast = Contrast.High)

    @Test
    fun drawnRtl() = capture(PhotoEditorPreviewData.drawn, layoutDirection = LayoutDirection.Rtl)

    @Test
    @Config(fontScale = 2f)
    fun drawnFontScale200() = capture(PhotoEditorPreviewData.drawn)

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun drawnLandscape() = capture(PhotoEditorPreviewData.drawn)

    @Test
    fun markingLight() = capture(PhotoEditorPreviewData.marking)

    @Test
    fun erasingDark() = capture(PhotoEditorPreviewData.erasing, ThemeMode.Dark)

    @Test
    fun turnedDrawnLight() = capture(PhotoEditorPreviewData.turnedDrawn)

    @Test
    fun openingLight() = capture(PhotoEditorPreviewData.opening)

    @Test
    fun missingLight() = capture(PhotoEditorPreviewData.missing)

    @Test
    fun unreadableDark() = capture(PhotoEditorPreviewData.unreadable, ThemeMode.Dark)

    @Test
    fun discardLight() = capture(PhotoEditorPreviewData.discarding)

    @Test
    fun discardDark() = capture(PhotoEditorPreviewData.discarding, ThemeMode.Dark)

    private fun capture(
        state: PhotoEditorUiState,
        themeMode: ThemeMode = ThemeMode.Light,
        amoled: Boolean = false,
        contrast: Contrast = Contrast.Standard,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) = captureRoboImage {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
            PingogramTheme(themeMode = themeMode, dynamicColor = false, amoled = amoled, contrast = contrast) {
                PhotoEditorScreen(state = state, photo = previewEditorPhoto(), onEvent = {})
            }
        }
    }
}
