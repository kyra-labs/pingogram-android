package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.ui.COMPACT
import dev.kyralabs.pingogram.feature.chats.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chats.ui.preview.DownloadsPreviewStates
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Downloads page (`docs/DESIGN_SYSTEM.md` §6 "Downloads"): the chips, "Pause all" or "Resume all", "Automatic
 * download", and the empty state of each part.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class DownloadsScreenTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<DownloadsEvent>()

    private fun setPage(state: DownloadsUiState) =
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                DownloadsScreen(state = state, onEvent = { events += it }, onBack = {})
            }
        }

    @Test
    fun `the chips, pause all and automatic download send their events`() {
        setPage(DownloadsPreviewStates.downloading)

        composeRule.onNodeWithText("Downloaded 3").performClick()
        composeRule.onNodeWithContentDescription("Pause all").performClick()
        composeRule.onNodeWithText("Automatic download").performClick()

        assertEquals(
            listOf(
                DownloadsEvent.ShowFilter(DownloadsFilter.Downloaded),
                DownloadsEvent.Bulk(BulkAction.PauseAll),
                DownloadsEvent.OpenAutomaticDownload,
            ),
            events,
        )
    }

    @Test
    fun `once everything left is paused the top bar resumes all`() {
        val state = DownloadsPreviewStates.downloading
        setPage(state.copy(counts = state.counts.copy(active = 0)))

        composeRule.onNodeWithContentDescription("Resume all").performClick()

        assertEquals(listOf(DownloadsEvent.Bulk(BulkAction.ResumeAll)), events)
    }

    @Test
    fun `without downloading files the part says so`() {
        setPage(DownloadsUiState(list = DownloadsList.Empty))
        composeRule.onNodeWithText("Nothing downloading").assertIsDisplayed()
    }

    @Test
    fun `without downloaded files the part says so`() {
        setPage(DownloadsUiState(filter = DownloadsFilter.Downloaded, list = DownloadsList.Empty))
        composeRule.onNodeWithText("No downloads yet").assertIsDisplayed()
    }
}
