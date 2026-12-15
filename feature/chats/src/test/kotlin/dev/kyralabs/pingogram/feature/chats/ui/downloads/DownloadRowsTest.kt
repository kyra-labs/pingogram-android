package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ListItemDefaults
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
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
 * The Downloads page's rows (`docs/DESIGN_SYSTEM.md` §6 "Downloads"): each read as one item with its progress or its
 * size and when it finished, showing its message and pausing or resuming.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class DownloadRowsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<DownloadsEvent>()

    private fun setRows(state: DownloadsUiState): List<DownloadRow> {
        val rows = (state.list as DownloadsList.Content).rows
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                Column {
                    rows.forEachIndexed { index, row ->
                        DownloadFileRow(
                            row = row,
                            shapes = ListItemDefaults.segmentedShapes(index, rows.size),
                            selected = false,
                            selectionMode = false,
                            onEvent = { events += it },
                        )
                    }
                }
            }
        }
        return rows
    }

    @Test
    fun `a downloading file is read as one item, shows its message and pauses`() {
        val first = setRows(DownloadsPreviewStates.downloading).first()

        val row =
            composeRule.onNodeWithContentDescription(
                "Engine notes, second draft.pdf, Ada Lovelace, 1.2 MB of 4.5 MB, downloading",
            )
        row.assertIsDisplayed().performClick()
        row.performCustomAction("Pause")

        assertEquals(listOf(DownloadsEvent.Open(first), DownloadsEvent.SetPaused(first.fileId, true)), events)
    }

    @Test
    fun `a paused file resumes`() {
        setRows(DownloadsPreviewStates.downloading)

        composeRule
            .onNodeWithContentDescription("Lecture 3.mp3, Charles Babbage, 3.0 MB of 12 MB, paused")
            .performCustomAction("Resume")

        assertEquals(listOf(DownloadsEvent.SetPaused(3, false)), events)
    }

    @Test
    fun `a file without a name is named by its kind`() {
        setRows(DownloadsPreviewStates.downloaded)

        composeRule.onNodeWithContentDescription("Photo, Ada Lovelace, 2.4 MB, downloaded 14:02").assertExists()
    }

    @Test
    fun `a downloaded file says when it finished and has no pause`() {
        setRows(DownloadsPreviewStates.downloaded)

        composeRule
            .onNodeWithContentDescription("Report.pdf, Analytical Society, 860 kB, downloaded Mon")
            .assertExists()
        composeRule.onNodeWithContentDescription("Pause").assertDoesNotExist()
    }

    @Test
    fun `screen readers remove a file or delete it from the phone`() {
        val report = setRows(DownloadsPreviewStates.downloaded).last()

        val row = composeRule.onNodeWithContentDescription("Report.pdf", substring = true)
        row.performCustomAction("Remove from downloads")
        row.performCustomAction("Delete from phone")

        assertEquals(
            listOf(DownloadsEvent.RemoveFile(report, deleteFromPhone = false), DownloadsEvent.RemoveFile(report, true)),
            events,
        )
    }

    private fun SemanticsNodeInteraction.performCustomAction(label: String) {
        val action = fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
        composeRule.runOnIdle { action.action() }
    }
}
