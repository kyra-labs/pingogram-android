package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.DeleteChatAction
import dev.kyralabs.pingogram.core.domain.model.DeleteChatOptions
import dev.kyralabs.pingogram.core.ui.text.UiText
import kotlinx.collections.immutable.ImmutableList

/** The confirmation before chats are deleted or left, which [DeleteChatDialog] shows. */
@Immutable
sealed interface DeleteDialog {
    /**
     * One chat, [title] as its row shows it: what deleting it does ([kind]) and, where the user may also delete it for
     * everyone, what that deletes ([forEveryone]).
     */
    data class Single(
        val chatId: Long,
        val title: UiText,
        val kind: DeleteKind,
        val forEveryone: DeleteForEveryone?,
    ) : DeleteDialog

    /** Several selected chats, each deleted or left for the current user only. */
    data class Bulk(
        val chatIds: ImmutableList<Long>,
    ) : DeleteDialog
}

/** What deleting a chat does for the current user, for the dialog's title and its confirm button. */
enum class DeleteKind {
    DeleteChat,
    LeaveGroup,
    LeaveChannel,
}

/** What deleting a chat for everyone deletes, for the label of the dialog's check box. */
enum class DeleteForEveryone {
    /** The conversation for its other user too, named by the chat's title. */
    OtherUser,

    /** The group, for all of its members; offered to its owner. */
    AllMembers,

    /** The channel, for all of its subscribers; offered to its owner. */
    AllSubscribers,
}

/**
 * The confirmation for deleting [chat], whose row shows [title], with what TDLib allows ([options]): leaving a group or
 * channel, or deleting the conversation; deleting it for everyone where allowed, for the other user of a private or
 * secret chat, or for all members or subscribers of a group or channel the user owns.
 */
fun deleteDialog(
    chat: Chat,
    title: UiText,
    options: DeleteChatOptions,
): DeleteDialog.Single {
    val type = chat.type
    val isChannel = type is ChatType.Supergroup && type.isChannel
    val isGroup = type is ChatType.BasicGroup || (type is ChatType.Supergroup && !type.isChannel)
    val kind =
        when {
            options.action == DeleteChatAction.Delete -> DeleteKind.DeleteChat
            isChannel -> DeleteKind.LeaveChannel
            else -> DeleteKind.LeaveGroup
        }
    val forEveryone =
        when {
            !options.canDeleteForEveryone -> null
            isChannel -> DeleteForEveryone.AllSubscribers
            isGroup -> DeleteForEveryone.AllMembers
            else -> DeleteForEveryone.OtherUser
        }
    return DeleteDialog.Single(chat.id, title, kind, forEveryone)
}
