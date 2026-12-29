package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.testing.assertStacked
import dev.kyralabs.pingogram.core.testing.withTexts
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.restore.RestorePromptCard
import dev.kyralabs.pingogram.feature.chats.ui.restore.RestorePromptUiState
import dev.kyralabs.pingogram.feature.chats.ui.stories.StoryUploadContent
import dev.kyralabs.pingogram.feature.chats.ui.stories.StoryUploadSheetScreenshotTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * The two buttons of the sheet of a story being posted and of the chat list's cards stand one above the other where
 * their labels don't fit side by side, at the normal font size.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class StackedButtonsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a story being posted has View above Stop`() {
        val posting = StoryUploadSheetScreenshotTest.STATES.getValue("posting")
        assertStacks(primary = R.string.stories_upload_view, secondary = R.string.stories_upload_stop) {
            StoryUploadContent(posting.upload, posting.cancel, canView = true, onEvent = {})
        }
    }

    @Test
    fun `the offer to restore from a kept folder has Restore above Not now`() =
        assertStacks(primary = R.string.restore_prompt_restore, secondary = R.string.restore_prompt_not_now) {
            RestorePromptCard(RestorePromptUiState.FromFolder("backup", Instant.EPOCH), onEvent = {})
        }

    @Test
    fun `the offer to restore from a file has Choose file above Not now`() =
        assertStacks(primary = R.string.restore_prompt_choose, secondary = R.string.restore_prompt_not_now) {
            RestorePromptCard(RestorePromptUiState.FromFile, onEvent = {})
        }

    @Test
    fun `the notification request has Allow above Not now`() =
        assertStacks(primary = R.string.notification_prompt_allow, secondary = R.string.notification_prompt_not_now) {
            NotificationPromptCard(NotificationPromptUiState.Ask, onEvent = {})
        }

    /** Shows [content] with labels of the test's own for the two buttons, too long for one line. */
    private fun assertStacks(
        primary: Int,
        secondary: Int,
        content: @Composable () -> Unit,
    ) {
        val texts = mapOf(primary to LONG_PRIMARY, secondary to LONG_SECONDARY)
        composeRule.setContent {
            CompositionLocalProvider(LocalResources provides composeRule.activity.resources.withTexts(texts)) {
                PingogramTheme(dynamicColor = false) { Surface { content() } }
            }
        }

        composeRule.assertStacked(LONG_PRIMARY, LONG_SECONDARY)
    }

    private companion object {
        const val LONG_PRIMARY = "Go on with this one now, and tell me as soon as all of it is done"
        const val LONG_SECONDARY = "Leave it as it is for today, and ask me about it again next week"
    }
}
