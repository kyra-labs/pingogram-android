package dev.kyralabs.pingogram.feature.chats.ui

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.domain.model.AppUpdateStatus
import dev.kyralabs.pingogram.core.domain.model.BackupFolder
import dev.kyralabs.pingogram.core.domain.model.NotificationPrompt
import dev.kyralabs.pingogram.core.domain.repository.BackupFolderRepository
import dev.kyralabs.pingogram.core.domain.repository.NotificationPromptRepository
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateRepository
import dev.kyralabs.pingogram.core.testing.FakeBackupFolderRepository
import dev.kyralabs.pingogram.core.testing.FakeBackupSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeDemoRepository
import dev.kyralabs.pingogram.core.testing.sampleAppUpdate
import dev.kyralabs.pingogram.core.ui.component.LocalUpdateLauncher
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.ui.restore.RestorePromptViewModel
import dev.kyralabs.pingogram.feature.chats.ui.update.UpdatePromptViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The cards above the chat list come one at a time, in their order, and only once those before them are known. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.VANILLA_ICE_CREAM], qualifiers = COMPACT)
class ChatListPromptsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /** What the phone keeps, which a test lets it answer when it wants to. */
    private val answers = MutableSharedFlow<NotificationPrompt>(replay = 1)
    private val folder = MutableSharedFlow<BackupFolder?>(replay = 1)
    private val backupSettings = FakeBackupSettingsRepository()

    @Test
    fun `the next card shows only once the one before is answered`() {
        answers.tryEmit(NotificationPrompt())
        folder.tryEmit(null)
        backupSettings.restorePromptPending.value = true
        setPrompts()
        // Nothing is allowed yet on a new phone, so it asks for notifications.
        assertShows(NOTIFICATIONS)

        answers.tryEmit(NotificationPrompt(isDismissed = true))
        assertShows(RESTORE)
        composeRule.onNodeWithText("Not now").performClick()

        assertShows(UPDATE)
    }

    @Test
    fun `the restore card waits while the notification state is unknown`() {
        folder.tryEmit(null)
        backupSettings.restorePromptPending.value = true
        setPrompts()
        assertShows(null)

        answers.tryEmit(NotificationPrompt(isDismissed = true))

        assertShows(RESTORE)
    }

    @Test
    fun `the update card waits while the notification state is unknown`() {
        folder.tryEmit(null)
        setPrompts()
        assertShows(null)

        answers.tryEmit(NotificationPrompt(isDismissed = true))

        assertShows(UPDATE)
    }

    @Test
    fun `the update card waits while the kept folder is read`() {
        answers.tryEmit(NotificationPrompt(isDismissed = true))
        setPrompts()
        assertShows(null)

        folder.tryEmit(null)

        assertShows(UPDATE)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.S_V2])
    fun `before Android 13 no card waits for the notification state`() {
        folder.tryEmit(null)
        setPrompts()

        assertShows(UPDATE)
    }

    private fun assertShows(title: String?) {
        composeRule.waitForIdle()
        listOf(NOTIFICATIONS, RESTORE, UPDATE).forEach { card ->
            val node = composeRule.onNodeWithText(card)
            if (card == title) node.assertIsDisplayed() else node.assertDoesNotExist()
        }
    }

    private fun setPrompts() {
        val notifications =
            object : NotificationPromptRepository by FakeNotificationPromptRepository() {
                override val prompt = answers
            }
        val folders =
            object : BackupFolderRepository by FakeBackupFolderRepository() {
                override val folder = this@ChatListPromptsTest.folder
            }
        val updates = FakeAppUpdateRepository(AppUpdateStatus(update = sampleAppUpdate, showsCard = true))
        val notificationPrompt = NotificationPromptViewModel(notifications)
        val restorePrompt = RestorePromptViewModel(folders, backupSettings, FakeDemoRepository())
        val updatePrompt = UpdatePromptViewModel(updates)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalUpdateLauncher provides {}) {
                    ChatListPrompts(
                        onOpenBackup = {},
                        notifications = notificationPrompt,
                        restore = restorePrompt,
                        update = updatePrompt,
                    )
                }
            }
        }
    }

    private companion object {
        const val NOTIFICATIONS = "Turn on notifications"
        const val RESTORE = "Restore settings from a backup?"
        const val UPDATE = "Pingogram 2.10.0 is out"
    }
}
