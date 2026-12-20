package dev.kyralabs.pingogram.feature.profile.chatinfo

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.GroupKind
import dev.kyralabs.pingogram.core.domain.model.MemberFilter
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.domain.model.OwnershipTransferCheck
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.ui.text.MentionTarget
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.profile.ui.ProfileHeader
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * What the info page of a group or channel shows (`REQUIREMENTS.md` FR-P3, FR-P4), apart from its shared media, which
 * is the profile's `SharedMediaUiState`.
 */
@Immutable
sealed interface ChatInfoUiState {
    data object Loading : ChatInfoUiState

    /** The chat could not be found ([DomainError.NotFound]) or read, because of [error]; [ChatInfoEvent.Retry]. */
    data class Error(
        val error: DomainError,
    ) : ChatInfoUiState

    /**
     * @property header the top bar's photo, title, "Public group · 1,024 members" and badges, as the profile's.
     * @property description the description with its links, mentions and hashtags; null without one.
     * @property link the public link or, for administrators of a private group, its primary invite link; null without.
     * @property members the first members and how many there are; null where the user may not list them.
     * @property id the chat's ID, only while Privacy and security's "Show IDs" is on.
     */
    data class Content(
        val header: ProfileHeader,
        val kind: GroupKind,
        val description: FormattedText? = null,
        val link: ChatLink? = null,
        val actions: ChatInfoActions = ChatInfoActions(),
        val members: MembersPreview? = null,
        val administration: ChatAdministration? = null,
        val dialog: ChatInfoDialog? = null,
        val id: Long? = null,
        val community: CommunityLink? = null,
    ) : ChatInfoUiState
}

/**
 * The link of a group or channel: its public `t.me/username` ([isPublic]), or its primary invite link. [url] is the
 * full link that copying, sharing and the QR code use; [text] what the row shows.
 */
@Immutable
data class ChatLink(
    val url: String,
    val text: String,
    val isPublic: Boolean,
) {
    override fun toString() = "ChatLink(isPublic=$isPublic, …)"
}

/**
 * What the user can do with the chat from its info page; an action that does not apply is false (or null).
 *
 * @property isMuted the chat's notifications are off; null until the chat is known.
 * @property canLeave the user is a member and can leave.
 * @property canDelete the user owns the group or channel and can delete it for everyone.
 * @property canClearHistory the history can be cleared for the user: groups, not channels.
 * @property isBusy leaving, deleting or clearing was asked for, and TDLib has not answered yet.
 * @property canExport the history can be exported: not where saving the chat's content is turned off.
 */
@Immutable
data class ChatInfoActions(
    val isMuted: Boolean? = null,
    val canLeave: Boolean = false,
    val canDelete: Boolean = false,
    val canClearHistory: Boolean = false,
    val isBusy: Boolean = false,
    val canExport: Boolean = false,
    /** The user may start a voice chat (`docs/adr/0023-group-voice-chats-and-live-streams.md`). */
    val canStartVoiceChat: Boolean = false,
)

/**
 * The first members of a group or channel, and how many it has ([totalCount]); [items] may be fewer than that, and
 * "All members" opens the rest. [isHidden] when the group hides its members from non-administrators; [canAdd] when
 * the user may add people, which "Add members" first offers.
 */
@Immutable
data class MembersPreview(
    val items: ImmutableList<MemberItem> = persistentListOf(),
    val totalCount: Int = 0,
    val isHidden: Boolean = false,
    val canAdd: Boolean = false,
)

/**
 * The rows administrators get, each where their rights allow it: editing the title and description, the default
 * permissions and slow mode (groups), the administrators, the invite links, the removed users, and a supergroup's
 * welcome messages.
 */
@Immutable
data class ChatAdministration(
    val canEditInfo: Boolean = false,
    /** How many of [Permission]'s switches members have on, where the user may change them (board 24e). */
    val allowedPermissions: Int? = null,
    val administratorCount: Int? = null,
    val canManageInviteLinks: Boolean = false,
    val bannedCount: Int? = null,
    val restrictedCount: Int? = null,
    val canViewBoosts: Boolean = false,
    val canEditSettings: Boolean = false,
    val isChannel: Boolean = false,
    val joinRequestCount: Int? = null,
    val canViewRecentActions: Boolean = false,
    val canViewStatistics: Boolean = false,
    val canManageWelcomeMessages: Boolean = false,
) {
    val isEmpty: Boolean
        get() =
            !canEditInfo && allowedPermissions == null && administratorCount == null && !canManageInviteLinks &&
                bannedCount == null && restrictedCount == null && !canViewBoosts && !canEditSettings &&
                joinRequestCount == null && !canViewRecentActions && !canViewStatistics && !canManageWelcomeMessages
}

/**
 * A member as their row shows them, on the info page and the members page.
 *
 * @property name the user's full name ("Deleted Account" for a deleted one), or a chat's title.
 * @property status "online", "last seen …", "bot"; null for chats.
 * @property role what the trailing label says: "Owner", "Admin", "Restricted", "Removed"; null for other members.
 * @property tag the member's tag (td_api.tl `chatMember.tag`), shown as a pill after the name; null without one.
 * @property isAdministrator the member is the owner or an administrator: their tag shows in the accent color.
 * @property actions what the current user may do to the member, from the row's menu; empty for none.
 * @property emojiStatusId the custom emoji of the user's emoji status, after the name as on their profile; 0 for none,
 *   for chats and for a deleted account.
 */
@Immutable
data class MemberItem(
    val sender: MessageSender,
    val name: UiText,
    val photo: ProfilePhoto?,
    val avatarId: Long,
    @param:DrawableRes val placeholderIcon: Int? = null,
    val status: UiText? = null,
    val isOnline: Boolean = false,
    val role: UiText? = null,
    val tag: String? = null,
    val isAdministrator: Boolean = false,
    val actions: ImmutableList<MemberAction> = persistentListOf(),
    val emojiStatusId: Long = 0,
) {
    /** The row's key in a list: users and chats have ids of their own kinds. */
    val key: String
        get() =
            when (sender) {
                is MessageSender.User -> "user:${sender.userId}"
                is MessageSender.Chat -> "chat:${sender.chatId}"
            }

    override fun toString() = "MemberItem(sender=$sender, actions=$actions, …)"
}

/** What an administrator may do to a member, from the row's menu. */
enum class MemberAction {
    /** Set, change or remove the member's tag, in the "Set tag" sheet; the user's own where the group allows it. */
    SetTag,

    /** Make the member an administrator, choosing their rights. */
    Promote,

    /** Change an administrator's rights. */
    EditRights,

    /** Take an administrator's rights away. */
    Dismiss,

    /** Choose what the member may still do. */
    Restrict,

    /** Lift a member's restrictions. */
    Unrestrict,

    /** Remove the member and keep them from coming back, after a confirmation. */
    Remove,

    /** Let a removed user come back. */
    Unban,
}

/** A confirmation the info page shows. */
@Immutable
sealed interface ChatInfoDialog {
    /** Leaving the group or channel. */
    data object Leave : ChatInfoDialog

    /** Deleting the group or channel for everyone, which cannot be undone. */
    data object Delete : ChatInfoDialog

    /** Clearing the history for the user. */
    data object ClearHistory : ChatInfoDialog

    /** The QR code of [url], in a sheet. */
    data class QrCode(
        val url: String,
    ) : ChatInfoDialog {
        override fun toString() = "QrCode(…)"
    }
}

/** What the user does on the info page, handled by [ChatInfoViewModel.onEvent]. */
sealed interface ChatInfoEvent {
    /** Look the chat up again after it failed. */
    data object Retry : ChatInfoEvent

    /** Mute or unmute the chat. */
    data object ToggleMute : ChatInfoEvent

    data object Leave : ChatInfoEvent

    data object Delete : ChatInfoEvent

    data object ClearHistory : ChatInfoEvent

    /** Do what the dialog shown asks to confirm. */
    data object Confirm : ChatInfoEvent

    /** Close the dialog or sheet shown without doing anything. */
    data object DismissDialog : ChatInfoEvent

    data object CopyLink : ChatInfoEvent

    /** Copy the chat's ID. */
    data object CopyId : ChatInfoEvent

    data object ShareLink : ChatInfoEvent

    data object ShowQrCode : ChatInfoEvent

    /** Open the page of the community the chat belongs to. */
    data object OpenCommunity : ChatInfoEvent

    /** Put the description on the clipboard. */
    data object CopyDescription : ChatInfoEvent

    /** A mention in the description was tapped: open who it names. */
    data class OpenMention(
        val target: MentionTarget,
    ) : ChatInfoEvent

    /** A member's row was tapped: open their profile. */
    data class OpenMember(
        val sender: MessageSender,
    ) : ChatInfoEvent

    /** Open the members page with [filter]. */
    data class OpenMembers(
        val filter: MemberFilter,
    ) : ChatInfoEvent

    /** "Add members" ("Add subscribers"). */
    data object AddMembers : ChatInfoEvent

    /** Open one of the pages the info page leads to. */
    data class Open(
        val page: ChatInfoPage,
    ) : ChatInfoEvent
}

/** The community a chat belongs to: its [id], and its [name], empty while TDLib has not announced it. */
@Immutable
data class CommunityLink(
    val id: Long,
    val name: String,
)

/** The pages the info page opens: those for administrators, and the export for anyone. */
enum class ChatInfoPage {
    EditInfo,

    /** Reactions, saving content, signatures, topics, the discussion group, upgrading. */
    Settings,
    Permissions,
    InviteLinks,

    /** The people waiting for an administrator to let them join. */
    JoinRequests,

    /** What each new member of a supergroup sees once, right after joining (the owner's board 20). */
    WelcomeMessages,

    /** What administrators and members did in the last 48 hours, for supergroups and channels. */
    RecentActions,

    /** The numbers and charts Telegram gives administrators of larger supergroups and channels. */
    Statistics,

    /** The boosts of a channel or supergroup, read only (`REQUIREMENTS.md` FR-P5). */
    Boosts,

    /** Exporting the chat's history (`docs/adr/0021-chat-export.md`), `:feature:chat`'s page. */
    Export,
}

/** One-off side effects of [ChatInfoViewModel], handled once by its route. */
sealed interface ChatInfoEffect {
    data class OpenChat(
        val chatId: Long,
    ) : ChatInfoEffect

    data class OpenProfile(
        val userId: Long,
    ) : ChatInfoEffect

    data class OpenMembers(
        val filter: MemberFilter,
    ) : ChatInfoEffect

    /** Open the page that adds people to the group or channel ([isChannel]). */
    data class AddMembers(
        val isChannel: Boolean,
    ) : ChatInfoEffect

    data class Open(
        val page: ChatInfoPage,
    ) : ChatInfoEffect

    /** Open the page of community [communityId], which the chat belongs to. */
    data class OpenCommunity(
        val communityId: Long,
    ) : ChatInfoEffect

    /** The user left or deleted the chat, which is gone from the lists: the page and the conversation close. */
    data object Left : ChatInfoEffect

    /** The history was cleared: a snackbar says so. */
    data object HistoryCleared : ChatInfoEffect

    /** The owner chose a next owner, but the ownership cannot be transferred now, because of [check]: a snackbar. */
    data class TransferUnavailable(
        val check: OwnershipTransferCheck,
    ) : ChatInfoEffect

    /** An action failed: a snackbar shows the error's text, none for [DomainError.Silent]. */
    data class ShowError(
        val error: DomainError,
    ) : ChatInfoEffect

    /** Put [text] on the clipboard; before Android 13 a snackbar says [what] was copied. */
    data class CopyText(
        val text: String,
        val what: CopiedChatText,
    ) : ChatInfoEffect {
        override fun toString() = "CopyText(what=$what, …)"
    }

    /** Share [text] through the system's share sheet. */
    data class Share(
        val text: String,
    ) : ChatInfoEffect {
        override fun toString() = "Share(…)"
    }
}

/** What [ChatInfoEffect.CopyText] copied, for its snackbar. */
enum class CopiedChatText {
    Link,
    Description,
    Id,
}
