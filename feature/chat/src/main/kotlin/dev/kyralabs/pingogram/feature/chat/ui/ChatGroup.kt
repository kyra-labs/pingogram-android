package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.BasicGroup
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatMemberStatus
import dev.kyralabs.pingogram.core.domain.model.SecretChat
import dev.kyralabs.pingogram.core.domain.model.Supergroup
import dev.kyralabs.pingogram.core.domain.model.canAddLinkPreviews

/**
 * The basic group or supergroup of a group or channel chat, the secret chat of a secret chat; none for other chats,
 * nor while unknown.
 */
internal data class ChatGroup(
    val basicGroup: BasicGroup? = null,
    val supergroup: Supergroup? = null,
    val secretChat: SecretChat? = null,
) {
    /** The user's membership of the group or channel; null while unknown, and for other chats. */
    val memberStatus: ChatMemberStatus? get() = basicGroup?.status ?: supergroup?.status

    /** Null while unknown, and for other chats. */
    val memberCount: Int? get() = basicGroup?.memberCount ?: supergroup?.memberCount
}

/** Whether a text the user sends to [chat] may carry a link preview, given their membership in [group]. */
internal fun canAddLinkPreviews(
    chat: Chat,
    group: ChatGroup,
): Boolean = chat.canAddLinkPreviews(group.memberStatus)
