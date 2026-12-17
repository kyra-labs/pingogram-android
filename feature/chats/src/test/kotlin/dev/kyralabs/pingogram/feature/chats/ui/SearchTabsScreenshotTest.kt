package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.feature.chats.ui.preview.SearchPreviewData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Global search's tabs (`docs/DESIGN_SYSTEM.md` §13.4 "Tabs"): the tab row with the Chats tab's suggestions and the
 * Contacts tab's every contact, in light and dark, at 200% font, and on an expanded window.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SearchTabsScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun chatsLight() = capture("chatsLight", SearchPreviewData.suggestions, ScreenshotVariant.Light)

    @Test
    fun chatsDark() = capture("chatsDark", SearchPreviewData.suggestions, ScreenshotVariant.Dark)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun chatsFontScale200() = capture("chatsFontScale200", SearchPreviewData.suggestions, ScreenshotVariant.Light)

    @Test
    @Config(qualifiers = EXPANDED)
    fun chatsExpanded() = capture("chatsExpanded", SearchPreviewData.suggestions, ScreenshotVariant.Light)

    @Test
    fun contactsLight() = capture("contactsLight", SearchPreviewData.allContacts, ScreenshotVariant.Light)

    @Test
    fun contactsDark() = capture("contactsDark", SearchPreviewData.allContacts, ScreenshotVariant.Dark)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun contactsFontScale200() = capture("contactsFontScale200", SearchPreviewData.allContacts, ScreenshotVariant.Light)

    @Test
    @Config(qualifiers = EXPANDED)
    fun contactsExpanded() = capture("contactsExpanded", SearchPreviewData.allContacts, ScreenshotVariant.Light)

    @Test
    fun channelsLight() = capture("channelsLight", SearchPreviewData.allChannels, ScreenshotVariant.Light)

    @Test
    fun channelsDark() = capture("channelsDark", SearchPreviewData.allChannels, ScreenshotVariant.Dark)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun channelsFontScale200() = capture("channelsFontScale200", SearchPreviewData.allChannels, ScreenshotVariant.Light)

    @Test
    @Config(qualifiers = EXPANDED)
    fun channelsExpanded() = capture("channelsExpanded", SearchPreviewData.allChannels, ScreenshotVariant.Light)

    @Test
    fun channelsFoundLight() = capture("channelsFoundLight", SearchPreviewData.channelResults, ScreenshotVariant.Light)

    @Test
    fun channelsFoundDark() = capture("channelsFoundDark", SearchPreviewData.channelResults, ScreenshotVariant.Dark)

    @Test
    fun appsLight() = capture("appsLight", SearchPreviewData.apps, ScreenshotVariant.Light)

    @Test
    fun appsDark() = capture("appsDark", SearchPreviewData.apps, ScreenshotVariant.Dark)

    @Test
    fun noChannelsLight() = capture("noChannelsLight", SearchPreviewData.noChannels, ScreenshotVariant.Light)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        state: SearchUiState,
        variant: ScreenshotVariant,
    ) {
        composeRule.setContent {
            ScreenshotTheme(variant) {
                SearchScreen(
                    state = state,
                    textFieldState = remember { TextFieldState(SearchPreviewData.queryOf(state)) },
                    onEvent = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }
}
