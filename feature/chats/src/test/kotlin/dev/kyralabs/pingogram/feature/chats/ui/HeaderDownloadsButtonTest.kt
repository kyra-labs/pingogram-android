package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import dev.kyralabs.pingogram.feature.chats.navigation.GlobalSearchState
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The Chats header's Downloads button (`docs/DESIGN_SYSTEM.md` §6 "Downloads", Entry (1)): only while downloads run or
 * just ended, saying how many and how far, opening the page; with goldens of it running and done.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class HeaderDownloadsButtonTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var downloads by mutableStateOf<HeaderDownloads>(HeaderDownloads.Hidden)
    private var opened = 0

    private fun show(variant: ScreenshotVariant = ScreenshotVariant.Light) {
        val actions =
            ChatListHeaderActions(
                search = GlobalSearchState(),
                searchOpen = mutableStateOf(false),
                openSearch = {},
                openAccount = {},
                openDownloads = { opened++ },
            )
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalHeaderDownloads provides { downloads }) {
                    ChatListScreen(
                        state = ChatListPreviewData.content,
                        onEvent = {},
                        summary = { ChatListPreviewData.summary },
                        headerActions = actions,
                        onEditFolder = {},
                    )
                }
            }
        }
    }

    @Test
    fun `shows only while downloads run or just ended, and opens the page`() {
        show()
        composeRule.onNodeWithContentDescription("Downloads", substring = true).assertDoesNotExist()

        downloads = HeaderDownloads.Running(3, 0.45f)
        composeRule.onNodeWithContentDescription("Downloads, 3 files, 45%").assertHasClickAction().performClick()
        assertEquals(1, opened)

        downloads = HeaderDownloads.Done
        composeRule.onNodeWithContentDescription("Downloads, done").assertExists()

        downloads = HeaderDownloads.Hidden
        composeRule.onNodeWithContentDescription("Downloads", substring = true).assertDoesNotExist()
    }

    @Test
    fun `says the files alone while no size is known`() {
        val resources = RuntimeEnvironment.getApplication().resources

        assertEquals("Downloads, 1 file", downloadsLabel(HeaderDownloads.Running(1, null), resources))
        assertEquals("Downloads, 2 files, 100%", downloadsLabel(HeaderDownloads.Running(2, 0.999f), resources))
    }

    @Test
    fun downloadsButtonLight() =
        capture(ScreenshotVariant.Light, "downloadsButton.light", HeaderDownloads.Running(3, 0.45f))

    @Test
    fun downloadsButtonDoneDark() = capture(ScreenshotVariant.Dark, "downloadsButtonDone.dark", HeaderDownloads.Done)

    private fun capture(
        variant: ScreenshotVariant,
        name: String,
        state: HeaderDownloads,
    ) {
        downloads = state
        show(variant)
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }
}
