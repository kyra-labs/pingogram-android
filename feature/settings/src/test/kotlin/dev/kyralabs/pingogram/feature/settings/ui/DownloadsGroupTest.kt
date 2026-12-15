package dev.kyralabs.pingogram.feature.settings.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadsFolder
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.ui.preview.SettingsPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Data and storage's "Downloads" group: the Downloads page's row, the folder, its picker, the way back to the default
 * and the gallery switch.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class DownloadsGroupTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<DownloadsFolderEvent>()
    private var picks = 0
    private var pageOpenings = 0

    private fun setScreen(
        folder: DownloadsFolder,
        counts: DownloadCounts? = null,
        withPage: Boolean = false,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                DataStorageScreen(
                    state = SettingsPreviewData.storage,
                    onEvent = {},
                    onOpenAutoDownload = {},
                    onOpenProxies = {},
                    onOpenNetworkUsage = {},
                    onBack = {},
                    downloadsFolder = folder,
                    onPickDownloadsFolder = { picks++ },
                    onDownloadsEvent = { events += it },
                    downloadCounts = counts,
                    onOpenDownloads = if (withPage) ({ pageOpenings++ }) else null,
                )
            }
        }
    }

    @Test
    fun `without a folder of the user's, the picker opens and the gallery switch waits for one`() {
        setScreen(DownloadsFolder.Default)

        composeRule.onNodeWithText("Download/Pingogram").performScrollTo().performClick()
        composeRule.onNodeWithText("Choose a folder first").performScrollTo()
        composeRule.onNodeWithText("Keep out of the gallery").assertIsNotEnabled()

        assertEquals(1, picks)
        composeRule.onNodeWithText("Use Download/Pingogram").assertDoesNotExist()
    }

    @Test
    fun `a chosen folder can be kept out of the gallery or given up for the default`() {
        setScreen(DownloadsFolder.Chosen("Holiday", isReachable = true, keepsOutOfGallery = true))

        composeRule.onNodeWithText("Holiday").performScrollTo()
        composeRule
            .onNodeWithText("Keep out of the gallery")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        composeRule.onNodeWithText("Use Download/Pingogram").performScrollTo().performClick()

        assertEquals(
            listOf(DownloadsFolderEvent.SetKeepsOutOfGallery(false), DownloadsFolderEvent.UseDefault),
            events,
        )
    }

    @Test
    fun `a folder that is gone says so, its switch disabled`() {
        setScreen(DownloadsFolder.Chosen("Holiday", isReachable = false, keepsOutOfGallery = false))

        composeRule.onNodeWithText("Can't reach this folder").performScrollTo()
        composeRule.onNodeWithText("Keep out of the gallery").assertIsNotEnabled()
    }

    @Test
    fun `the Downloads page's row counts its files and opens it`() {
        setScreen(DownloadsFolder.Default, DownloadCounts(active = 2, paused = 1, completed = 14), withPage = true)

        composeRule.onNodeWithText("3 downloading · 14 downloaded").performScrollTo().performClick()

        assertEquals(1, pageOpenings)
    }

    @Test
    fun `the row says either count alone, or that nothing was downloaded`() {
        var counts by mutableStateOf(DownloadCounts(paused = 1))
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                DownloadsGroup(DownloadsFolder.Default, {}, {}, counts, onOpenDownloads = {})
            }
        }

        composeRule.onNodeWithText("1 downloading").assertExists()
        counts = DownloadCounts(completed = 1)
        composeRule.onNodeWithText("1 downloaded").assertExists()
        counts = DownloadCounts()
        composeRule.onNodeWithText("No downloads yet").assertExists()
    }

    @Test
    fun `without a way to the page, no row for it`() {
        setScreen(DownloadsFolder.Default, DownloadCounts(completed = 14))

        composeRule.onNodeWithText("14 downloaded").assertDoesNotExist()
        composeRule.onNodeWithText("Save to Downloads folder").performScrollTo()
    }
}
