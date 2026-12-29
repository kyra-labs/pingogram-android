package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.bookmarks.BookmarkSheetContent
import dev.kyralabs.pingogram.feature.chat.ui.bookmarks.BookmarkSheetPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerBar
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerBarRow
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedBar
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedMessagesBar
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedThumbnail
import dev.kyralabs.pingogram.feature.chat.ui.preview.ReplyPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.reminders.ReminderSheetContent
import dev.kyralabs.pingogram.feature.chat.ui.reminders.ReminderSheetPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.reply.ReplyChatsContent

/**
 * The places outside its bubble that show a message's words (`REQUIREMENTS.md` FR-X25), each with a message whose
 * [WORD] appears nowhere else in them.
 */
internal object PrivacyOutsideScenes {
    const val WORD = "turquoise"
    const val SENDER = "Grace Hopper"
    const val THUMBNAIL_FILE = 410

    private val words = UiText.Plain("The turquoise lighthouse opens on Thursday")

    val pinned =
        PinnedBar(
            messageId = 21,
            position = 3,
            count = 5,
            sender = UiText.Plain(SENDER),
            preview = words,
            canUnpin = false,
            thumbnail = PinnedThumbnail.Picture(THUMBNAIL_FILE),
        )

    val reply = ComposerBar.Reply(12, UiText.Plain(SENDER), words)

    val edit = ComposerBar.Edit(13, words, canBeEmpty = false)

    val bookmark = BookmarkSheetPreviewData.new.copy(sender = UiText.Plain(SENDER), text = words)

    val reminder = ReminderSheetPreviewData.new.copy(sender = UiText.Plain(SENDER), text = words)

    val reminderWithoutSender = reminder.copy(sender = null)

    val replyElsewhere = ReplyPreviewData.chatPicker.copy(preview = words)

    @Composable
    fun PinnedScene(onEvent: (ChatEvent) -> Unit = {}) = Sheet { PinnedMessagesBar(pinned, onEvent) }

    @Composable
    fun StripScene(
        bar: ComposerBar,
        onShow: (Long) -> Unit = {},
        onClose: () -> Unit = {},
    ) = Sheet { ComposerBarRow(bar, onShow, onClose) }

    @Composable
    fun BookmarkScene() = Sheet { BookmarkSheetContent(bookmark, onEvent = {}) }

    @Composable
    fun ReminderScene(withSender: Boolean = true) =
        Sheet { ReminderSheetContent(if (withSender) reminder else reminderWithoutSender, onEvent = {}) }

    @Composable
    fun ReplyElsewhereScene() = Sheet { ReplyChatsContent(replyElsewhere, remember { TextFieldState() }, onEvent = {}) }

    /** The pinned bar over the strip above the field, as a conversation has both. */
    @Composable
    fun BarsScene() =
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.padding(MaterialTheme.spacing.small),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
            ) {
                PinnedMessagesBar(pinned, onEvent = {})
                ComposerBarRow(reply, onShow = {}, onClose = {})
            }
        }

    @Composable
    private fun Sheet(content: @Composable ColumnScope.() -> Unit) =
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { Column(content = content) }
}
