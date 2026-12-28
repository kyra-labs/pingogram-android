package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of a profile photo in the finger's hold, down and aside over the page it came from: rounder where it goes
 * back to the header than where it goes back to the carousel.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class HeldProfilePhotoScreenshotTest : MediaViewerFlightScene() {
    @Test
    fun headerLight() = capture("header.light", MediaFlightPlace.ProfileHeader, CircleShape, ThemeMode.Light)

    @Test
    fun headerDark() = capture("header.dark", MediaFlightPlace.ProfileHeader, CircleShape, ThemeMode.Dark)

    @Test
    fun carouselLight() = capture("carousel.light", MediaFlightPlace.ProfileCarousel, CARD, ThemeMode.Light)

    @Test
    fun carouselDark() = capture("carousel.dark", MediaFlightPlace.ProfileCarousel, CARD, ThemeMode.Dark)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        place: MediaFlightPlace,
        shape: CornerBasedShape,
        themeMode: ThemeMode,
    ) {
        showOverlay(place, shape, themeMode) { MediaViewerScreen(photos(), onEvent = {}, onBack = {}) }
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        composeRule.onRoot().performTouchInput {
            down(center)
            repeat(STEPS) { moveBy(Offset(width * ASIDE / STEPS, height * DOWN / STEPS)) }
        }
        frame()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        const val STEPS = 10
        const val ASIDE = 0.06f
        const val DOWN = 0.2f

        /** `extraLarge`, the shape of a photo in the carousel. */
        val CARD = RoundedCornerShape(28.dp)
    }
}
