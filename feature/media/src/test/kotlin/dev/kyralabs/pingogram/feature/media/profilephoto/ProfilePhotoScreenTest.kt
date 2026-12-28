package dev.kyralabs.pingogram.feature.media.profilephoto

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.ui.COMPACT
import dev.kyralabs.pingogram.feature.media.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.media.ui.MediaActions
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerEvent
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerScreen
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerUiState
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import dev.kyralabs.pingogram.feature.media.ui.preview.PreviewImages
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the media viewer offers and says on a user's profile photo: nothing that is about messages. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ProfilePhotoScreenTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<MediaViewerEvent>()

    @Test
    fun `share and save are all it offers, in the toolbar and to screen readers`() {
        show(MediaPreviewData.profilePhoto)

        events.clear()
        composeRule.onNode(hasContentDescription("Share")).performClick()
        composeRule.onNode(hasContentDescription("Save to gallery")).performClick()

        assertEquals(listOf(MediaViewerEvent.Share, MediaViewerEvent.Save), events)
        composeRule.onNode(hasContentDescription("More options")).assertDoesNotExist()
        val page = "Photo, 1 of 12, Ada Lovelace, Oct 18, 9:41 AM"
        assertEquals(listOf("Next", "Zoom in", "Save to gallery", "Share"), pageActions(page))
    }

    @Test
    fun `where the chat protects its content there is no toolbar`() {
        show(MediaPreviewData.profilePhoto.copy(actions = MediaActions()))

        listOf("Share", "Save to gallery", "More options").forEach {
            composeRule.onNode(hasContentDescription(it)).assertDoesNotExist()
        }
    }

    @Test
    fun `before Telegram names the photo there is no date and no position to say`() {
        val named = MediaPreviewData.profilePhoto
        show(named.copy(items = persistentListOf(named.current.copy(date = "")), count = null))

        assertEquals(listOf("Zoom in", "Save to gallery", "Share"), pageActions("Photo, Ada Lovelace"))
    }

    private fun pageActions(description: String): List<String> =
        composeRule
            .onNode(hasContentDescription(description))
            .fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]
            .map { it.label }

    private fun show(state: MediaViewerUiState) {
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                PingogramTheme(dynamicColor = false) {
                    PreviewImages(loading = false) { MediaViewerScreen(state, onEvent = events::add, onBack = {}) }
                }
            }
        }
        composeRule.waitForIdle()
    }
}
