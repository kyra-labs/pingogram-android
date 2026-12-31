package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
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
 * Selection mode on the Downloads page (`docs/DESIGN_SYSTEM.md` §6 "Downloads", Selection): a long press selects, a
 * tap then selects or deselects, the top bar selects all or leaves selection mode, and the floating toolbar acts on
 * the selected files.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class DownloadsSelectionScreenTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<DownloadsEvent>()

    private val haptics = RecordingHaptics()

    private val rows = (DownloadsPreviewStates.downloading.list as DownloadsList.Content).rows

    private fun setPage(state: DownloadsUiState) =
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                    DownloadsScreen(state = state, onEvent = { events += it }, onBack = {})
                }
            }
        }

    private fun row(name: String) = composeRule.onNodeWithContentDescription(name, substring = true)

    @Test
    fun `a long press selects a file and a tap opens it`() {
        setPage(DownloadsPreviewStates.downloading)

        row("Engine notes").performTouchInput { longClick() }
        row("Lecture 3").performClick()

        assertEquals(listOf(DownloadsEvent.ToggleSelected(rows[0]), DownloadsEvent.Open(rows[2])), events)
    }

    @Test
    fun `a long press vibrates once`() {
        setPage(DownloadsPreviewStates.downloading)

        row("Engine notes").performTouchInput { longClick() }

        assertEquals(listOf(HapticFeedbackType.LongPress), haptics.played)
    }

    @Test
    fun `in selection mode a tap vibrates as a toggle, on and off`() {
        setPage(DownloadsPreviewStates.selecting)

        row("Analytical Society").performClick()
        row("Engine notes").performClick()

        assertEquals(listOf(HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff), haptics.played)
    }

    @Test
    fun `in selection mode a tap selects, and the top bar selects all or closes`() {
        setPage(DownloadsPreviewStates.selecting)

        composeRule.onNodeWithText("2 selected").assertIsDisplayed()
        row("Engine notes").assertIsOn()
        row("Analytical Society").assertIsOff().performClick()
        composeRule.onNodeWithContentDescription("Select all").performClick()
        composeRule.onNodeWithContentDescription("Close selection").performClick()

        assertEquals(
            listOf(
                DownloadsEvent.ToggleSelected(rows[1]),
                DownloadsEvent.SelectAll,
                DownloadsEvent.CloseSelection,
            ),
            events,
        )
    }

    @Test
    fun `the toolbar pauses, resumes, removes and deletes the selection`() {
        setPage(DownloadsPreviewStates.selecting)

        composeRule.onNodeWithContentDescription("Pause").performClick()
        composeRule.onNodeWithContentDescription("Resume").performClick()
        composeRule.onNodeWithContentDescription("Remove from downloads").performClick()
        composeRule.onNodeWithContentDescription("Delete from phone").performClick()

        assertEquals(
            listOf(
                DownloadsEvent.SetSelectedPaused(paused = true),
                DownloadsEvent.SetSelectedPaused(paused = false),
                DownloadsEvent.RemoveSelected(deleteFromPhone = false),
                DownloadsEvent.RemoveSelected(deleteFromPhone = true),
            ),
            events,
        )
    }

    @Test
    fun `the toolbar offers pause only while a selected file downloads`() {
        val state = DownloadsPreviewStates.selecting
        setPage(state.copy(selection = state.selection?.copy(canPause = false)))

        composeRule.onNodeWithContentDescription("Pause").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Resume").assertIsDisplayed()
    }

    @Test
    fun `outside selection mode there is no toolbar`() {
        setPage(DownloadsPreviewStates.downloading)

        composeRule.onNodeWithContentDescription("Remove from downloads").assertDoesNotExist()
    }
}
