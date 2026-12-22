package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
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
 * download", the empty state of each part, "Clear downloaded" and the dialogs asking before files leave the list.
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

    @Test
    fun `clear downloaded is in the overflow menu while anything is downloaded`() {
        setPage(DownloadsPreviewStates.downloaded)

        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Clear downloaded").performClick()

        assertEquals(listOf(DownloadsEvent.ClearDownloaded), events)
    }

    @Test
    fun `nothing downloaded, there is nothing to clear`() {
        setPage(DownloadsPreviewStates.downloading.copy(counts = DownloadCounts(active = 1)))

        composeRule.onNodeWithContentDescription("More options").assertDoesNotExist()
    }

    @Test
    fun `deleting says how much it frees and confirms`() {
        setPage(DownloadsUiState(confirm = DownloadsConfirm.Selected(2, 12_400_000, deleteFromPhone = true)))

        composeRule.onNodeWithText("Delete 2 files from this phone?").assertIsDisplayed()
        composeRule.onNodeWithText("Frees 12 MB.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Delete").performClick()

        assertEquals(listOf(DownloadsEvent.ConfirmRemoval), events)
    }

    @Test
    fun `removing one file says it stays on the phone, and cancels`() {
        setPage(DownloadsUiState(confirm = DownloadsConfirm.Selected(1, 860_000, deleteFromPhone = false)))

        composeRule.onNodeWithText("Remove 1 file from downloads?").assertIsDisplayed()
        composeRule.onNodeWithText("It stays on this phone (860 kB) and in its chat.").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()

        assertEquals(listOf(DownloadsEvent.DismissRemoval), events)
    }

    @Test
    fun `deleting one file speaks of one file`() {
        setPage(DownloadsUiState(confirm = DownloadsConfirm.Selected(1, 860_000, deleteFromPhone = true)))

        composeRule
            .onNodeWithText("Frees 860 kB. It stays in its chat and can be downloaded again.")
            .assertIsDisplayed()
    }

    @Test
    fun `removing several files speaks of all of them`() {
        setPage(DownloadsUiState(confirm = DownloadsConfirm.Selected(21, 12_400_000, deleteFromPhone = false)))

        composeRule.onNodeWithText("They stay on this phone (12 MB) and in their chats.").assertIsDisplayed()
    }

    @Test
    fun `clearing downloaded offers the choice`() {
        setPage(DownloadsUiState(confirm = DownloadsConfirm.ClearDownloaded(14, 230_000_000)))

        composeRule.onNodeWithText("Clear 14 downloaded files?").assertIsDisplayed()
        composeRule.onNodeWithText("Frees 230 MB").performClick()
        composeRule.onNodeWithText("Remove").performClick()

        assertEquals(listOf(DownloadsEvent.ChooseDeleteFromPhone(true), DownloadsEvent.ConfirmRemoval), events)
    }
}
