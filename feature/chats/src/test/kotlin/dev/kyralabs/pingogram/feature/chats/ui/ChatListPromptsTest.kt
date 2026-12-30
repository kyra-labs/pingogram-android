package dev.kyralabs.pingogram.feature.chats.ui

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.FakeBackupFolderRepository
import dev.kyralabs.pingogram.core.testing.FakeBackupSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeDemoRepository
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.ui.restore.RestorePromptViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The cards above the chat list come one at a time, in their order. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.VANILLA_ICE_CREAM], qualifiers = COMPACT)
class ChatListPromptsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val backupSettings = FakeBackupSettingsRepository().apply { restorePromptPending.value = true }

    @Test
    fun `the next card shows only once the one before is answered`() {
        // Nothing is allowed yet on a new phone, so it asks for notifications.
        setPrompts()
        composeRule.onNodeWithText(NOTIFICATIONS).assertIsDisplayed()
        composeRule.onNodeWithText(RESTORE).assertDoesNotExist()

        composeRule.onNodeWithText("Not now").performClick()

        composeRule.onNodeWithText(NOTIFICATIONS).assertDoesNotExist()
        composeRule.onNodeWithText(RESTORE).assertIsDisplayed()
    }

    private fun setPrompts() {
        val notifications = NotificationPromptViewModel(FakeNotificationPromptRepository())
        val restore = RestorePromptViewModel(FakeBackupFolderRepository(), backupSettings, FakeDemoRepository())
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatListPrompts(onOpenBackup = {}, notifications = notifications, restore = restore)
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        const val NOTIFICATIONS = "Turn on notifications"
        const val RESTORE = "Restore settings from a backup?"
    }
}
