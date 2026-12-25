package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** [UnsentAttachmentNotices]: the shell's snackbars of what a chat left meanwhile could not send. */
@RunWith(RobolectricTestRunner::class)
class UnsentAttachmentNoticesTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val unsent = UnsentAttachments()

    private fun setShell() {
        val viewModel = UnsentAttachmentsViewModel(unsent)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val snackbars = remember { SnackbarHostState() }
                UnsentAttachmentNotices(snackbars, viewModel)
                SnackbarHost(snackbars)
            }
        }
    }

    @Test
    fun `a refusal from before the shell showed is told once it does, with its reason`() {
        unsent.add(DomainError.SendingNotAllowed)

        setShell()

        composeRule.onNodeWithText("Not sent to the chat you left. $NOT_ALLOWED").assertIsDisplayed()
    }

    @Test
    fun `a refusal without a text for the user is told without a reason`() {
        setShell()

        unsent.add(DomainError.Silent)

        composeRule.onNodeWithText("Not sent to the chat you left.").assertIsDisplayed()
    }

    private companion object {
        const val NOT_ALLOWED = "You can't send this kind of message here."
    }
}
