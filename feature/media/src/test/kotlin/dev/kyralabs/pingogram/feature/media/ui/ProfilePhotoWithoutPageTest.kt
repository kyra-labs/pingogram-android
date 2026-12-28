package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A profile photo that is in the viewer before TDLib has given its page, as one far down a long list of them. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class ProfilePhotoWithoutPageTest : MediaViewerFlightScene() {
    private var state by mutableStateOf<MediaViewerUiState>(MediaViewerUiState.Loading)

    @Test
    fun `the picture that flew in shows until the viewer says why there is no page`() {
        openLoading(MediaFlightPlace.ProfileHeader)
        assertNotNull(flight.still)

        state = MediaViewerUiState.Unavailable
        repeat(2) { frame() }
        assertNull(flight.still)
    }

    @Test
    fun `it leaves the screen to an error and its retry`() {
        openLoading(MediaFlightPlace.ProfileHeader)

        state = MediaViewerUiState.Error(DomainError.Network)
        repeat(2) { frame() }
        assertNull(flight.still)
    }

    @Test
    fun `a message's media does not wait for its page`() {
        openLoading(MediaFlightPlace.Message)
        assertNull(flight.still)
    }

    private fun openLoading(place: MediaFlightPlace) {
        showOverlay(place, CircleShape) { MediaViewerScreen(state, onEvent = {}, onBack = {}) }
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
        repeat(2) { frame() }
    }
}
