package dev.kyralabs.pingogram.feature.profile.chatinfo

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.domain.model.GroupKind
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.profile.R
import dev.kyralabs.pingogram.feature.profile.ui.COMPACT
import dev.kyralabs.pingogram.feature.profile.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.core.ui.R as UiR

/** The info page's confirmations send [ChatInfoEvent.Confirm] from their confirm button and dismiss with "Cancel". */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatInfoDialogsTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatInfoEvent>()

    @Test
    fun `leaving a channel asks with the channel's title and confirms`() {
        setDialog(ChatInfoDialog.Leave, GroupKind.Channel)

        inDialog(R.string.chat_info_leave_channel_title).assertExists()
        inDialog(R.string.chat_info_action_leave).performClick()

        assertEquals(listOf(ChatInfoEvent.Confirm), events)
    }

    @Test
    fun `deleting a group for everyone confirms`() {
        setDialog(ChatInfoDialog.Delete, GroupKind.Supergroup)

        inDialog(R.string.chat_info_delete_group_title).assertExists()
        inDialog(R.string.chat_info_delete_confirm).performClick()

        assertEquals(listOf(ChatInfoEvent.Confirm), events)
    }

    @Test
    fun `cancel closes clearing the history without clearing it`() {
        setDialog(ChatInfoDialog.ClearHistory, GroupKind.Supergroup)

        inDialog(R.string.chat_info_clear_history_title).assertExists()
        inDialog(UiR.string.dialog_cancel).performClick()

        assertEquals(listOf(ChatInfoEvent.DismissDialog), events)
    }

    private fun setDialog(
        dialog: ChatInfoDialog,
        kind: GroupKind,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatInfoDialogs(dialog = dialog, title = "Pingogram Beta", kind = kind, onEvent = { events += it })
            }
        }
    }

    /** The text [id] in the dialog. */
    private fun inDialog(
        @StringRes id: Int,
    ) = composeRule.onNode(hasText(composeRule.activity.getString(id)) and hasAnyAncestor(isDialog()))
}
