package dev.kyralabs.pingogram.core.domain.model

import kotlinx.collections.immutable.ImmutableList

/**
 * A basic group (a small group) as TDLib knows it (`GroupRepository`), behind a chat of [ChatType.BasicGroup]. Plain
 * data, mapped from TDLib's `basicGroup` by `core:data`; it holds nothing private, so it can be logged.
 */
data class BasicGroup(
    val id: Long,
    val memberCount: Int,
    /** The current user's membership. */
    val status: ChatMemberStatus,
    /** False once the group was deactivated, e.g. upgraded to a supergroup; then nobody can send messages. */
    val isActive: Boolean,
    /** The supergroup the group was upgraded to; null if it was not. */
    val upgradedToSupergroupId: Long?,
)

/**
 * A supergroup or channel as TDLib knows it (`GroupRepository`), behind a chat of [ChatType.Supergroup]: badges, names
 * and membership for the chat list (`REQUIREMENTS.md` FR-L2). Plain data, mapped from TDLib's `supergroup` by
 * `core:data`.
 *
 * `toString()` leaves the usernames out, so a supergroup can be logged.
 */
data class Supergroup(
    val id: Long,
    /** Active usernames without `@`, the one to show first; empty for a private group or channel. */
    val usernames: ImmutableList<String>,
    /**
     * Members (subscribers of a channel); 0 if unknown. TDLib knows it only for supergroups it received in some lists
     * (td_api.tl `supergroup`); the full info of the supergroup always has it.
     */
    val memberCount: Int,
    /** The current user's membership. */
    val status: ChatMemberStatus,
    /** A channel, where only administrators post; otherwise a group. */
    val isChannel: Boolean,
    /** A group with topics. */
    val isForum: Boolean,
    /** A forum that shows its topics as tabs above its messages, not as a list (td_api.tl `has_forum_tabs`). */
    val hasForumTabs: Boolean = false,
    /** Verified by Telegram; shown as a badge. */
    val isVerified: Boolean,
    /** Many users reported it as a scam; shown as a warning badge. */
    val isScam: Boolean,
    /** Many users reported it as impersonating someone; shown as a warning badge. */
    val isFake: Boolean,
    /** Joining sends a request that an administrator accepts (td_api.tl `supergroup.join_by_request`). */
    val joinByRequest: Boolean = false,
    /**
     * Only members may write: a channel's discussion group where commenting needs joining. Without it, anyone may
     * comment on the channel's posts (td_api.tl `supergroup.join_to_send_messages`).
     */
    val joinToSendMessages: Boolean = false,
    /**
     * A channel whose subscribers can write to its administrators (td_api.tl `supergroup.has_direct_messages_group`),
     * in the chat its full info names.
     */
    val hasDirectMessages: Boolean = false,
    /**
     * The chat where a channel's subscribers write to its administrators (td_api.tl
     * `supergroup.is_direct_messages_group`): each subscriber sees their own messages there, the administrators every
     * subscriber's ([isAdministeredDirectMessages]).
     */
    val isDirectMessages: Boolean = false,
    /** A channel's direct messages chat the user administers (td_api.tl `is_administered_direct_messages_group`). */
    val isAdministeredDirectMessages: Boolean = false,
    /**
     * The Telegram Stars each message costs non-administrators (td_api.tl `supergroup.paid_message_star_count`); 0 for
     * free messages.
     */
    val paidMessageStarCount: Long = 0,
    /**
     * When the user joined, or, for one they are not a member of, when it was created (td_api.tl `supergroup.date`): a
     * Unix timestamp; 0 if unknown.
     */
    val joinedDate: Long = 0,
) {
    override fun toString() = "Supergroup(id=$id, status=$status, isChannel=$isChannel, isForum=$isForum, …)"
}

/**
 * The chat where a channel's subscribers write to its administrators (td_api.tl
 * `supergroupFullInfo.direct_messages_chat_id`): [chatId], and [supergroupId], the supergroup behind it, which says
 * whether messages there cost Telegram Stars.
 */
data class DirectMessagesChat(
    val chatId: Long,
    val supergroupId: Long,
)

/** The current user's membership of a group or channel (td_api.tl `ChatMemberStatus`). */
sealed interface ChatMemberStatus {
    /** Whether the current user is in the group or channel. */
    val isMember: Boolean

    /** The owner, with every right. An owner who left stays the owner, and can still delete the group or channel. */
    data class Creator(
        override val isMember: Boolean,
    ) : ChatMemberStatus

    /**
     * With rights beyond a member's. Administrators can always write in a group; in a channel only with
     * [canPostMessages] (td_api.tl `chatAdministratorRights.can_post_messages`).
     */
    data class Administrator(
        val canPostMessages: Boolean,
    ) : ChatMemberStatus {
        override val isMember = true
    }

    data object Member : ChatMemberStatus {
        override val isMember = true
    }

    /**
     * With fewer rights than other members; also a former member who stays restricted on return ([isMember] false).
     * [canSendBasicMessages] is whether the restriction still lets them send text; the chat's own [ChatPermissions] for
     * every member apply on top of it.
     */
    data class Restricted(
        override val isMember: Boolean,
        val canSendBasicMessages: Boolean,
        /** Whether the restriction still lets their texts carry a link preview. */
        val canAddLinkPreviews: Boolean = canSendBasicMessages,
    ) : ChatMemberStatus

    data object Left : ChatMemberStatus {
        override val isMember = false
    }

    /** Removed and kept from coming back; also the status in a deactivated basic group. */
    data object Banned : ChatMemberStatus {
        override val isMember = false
    }
}
