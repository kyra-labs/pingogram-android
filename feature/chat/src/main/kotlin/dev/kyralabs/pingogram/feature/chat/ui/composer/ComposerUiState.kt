package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.domain.model.BasicGroup
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatMemberStatus
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.SecretChat
import dev.kyralabs.pingogram.core.domain.model.SecretChatState
import dev.kyralabs.pingogram.core.domain.model.Supergroup
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.model.WriteAccess
import dev.kyralabs.pingogram.core.domain.model.writeAccess
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.bot.ComposerBotButton
import dev.kyralabs.pingogram.feature.chat.ui.sendas.SendAsChoice
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** What the bottom of the conversation shows (`REQUIREMENTS.md` FR-C5): the composer, why there is none, or nothing. */
@Immutable
sealed interface ComposerUiState {
    /** Nothing: the chat is not known yet, or it is a channel the user reads without posting. */
    data object Hidden : ComposerUiState

    /** No composer, and a short label in its place that says why: [reason]. */
    data class Unavailable(
        val reason: UiText,
    ) : ComposerUiState

    /**
     * A public group or channel the user is not in (`REQUIREMENTS.md` FR-P5): "Join" in the composer's place, "Join
     * channel" for a [isChannel], or "Request to join" where administrators accept new members ([requestsToJoin]);
     * busy while Telegram is asked ([isJoining]).
     */
    data class Join(
        val isChannel: Boolean,
        val requestsToJoin: Boolean,
        val isJoining: Boolean = false,
    ) : ComposerUiState

    /**
     * A channel the user reads, whose subscribers can write to its administrators (td_api.tl
     * `supergroup.has_direct_messages_group`): "Message channel" in the composer's place, which opens [chatId], the
     * user's thread with the channel; where each message costs Telegram Stars ([starCount] > 0), "Message · 10 ★" with
     * a note that Pingogram can't pay yet.
     */
    data class MessageChannel(
        val chatId: Long,
        val starCount: Long,
    ) : ComposerUiState

    /**
     * A private chat with a bot that has no messages yet, or that a start link opened: "Start" in the composer's place,
     * which starts the bot (`sendBotStartMessage`) once tapped; busy while Telegram is asked ([isStarting]).
     */
    data class BotStart(
        val isStarting: Boolean = false,
    ) : ComposerUiState

    /**
     * The composer. [canSchedule] whether its send menu offers scheduling, which secret chats do not allow; [bar] the
     * message it replies to or edits, shown above the text field; null for a new message. [linkPreview] the preview of
     * the first link in its text, shown under that; null without one. [attachOptions] what its
     * attach button offers, as the chat allows; empty hides the button, as while editing. [sendAs] who new messages go
     * out as, where the user can choose (its avatar opens the send-as picker); null hides it, as while editing. [bot]
     * the button of the chat's bots at the start of the pill, where they offer commands or a menu; null hides it, as
     * while editing. [canRepeat] whether scheduling offers to repeat the message (`SendOptions.repeatPeriod`), which
     * Telegram allows Telegram Premium subscribers only. [canSuggestPost] whether its send menu offers "Suggest as a
     * post" (`SendOptions.suggestAsPost`): in a channel's direct messages, to a subscriber.
     */
    data class Available(
        val canSchedule: Boolean,
        val bar: ComposerBar? = null,
        val linkPreview: ComposerLinkStrip? = null,
        val attachOptions: ImmutableList<AttachOption> = persistentListOf(),
        val sendAs: SendAsChoice? = null,
        val bot: ComposerBotButton? = null,
        val canRepeat: Boolean = false,
        val canSuggestPost: Boolean = false,
        val hasSnippets: Boolean = false,
    ) : ComposerUiState
}

/** The bar above the text field: the message the composer replies to or edits (`REQUIREMENTS.md` FR-C5, FR-C6). */
@Immutable
sealed interface ComposerBar {
    /** The message, which tapping the bar shows in the list. */
    val messageId: Long

    /** One line of the message: its text, or what kind of message it is. */
    val preview: UiText

    /**
     * Replying to message [messageId]: its [sender]'s name, "You" for the user's own, as reply quotes say ("Reply to
     * Ada in Team chat" for a message of another chat, [isElsewhere], which the bar does not show in this list).
     * Without a sender while the message loads. A quote reply ([isQuote]) shows the quoted part as its [preview].
     */
    data class Reply(
        override val messageId: Long,
        val sender: UiText?,
        override val preview: UiText,
        val isQuote: Boolean = false,
        val isElsewhere: Boolean = false,
    ) : ComposerBar {
        override fun toString() = "Reply(messageId=$messageId, isQuote=$isQuote, isElsewhere=$isElsewhere, …)"
    }

    /**
     * Editing message [messageId]: the send button becomes a check that saves the edit. [canBeEmpty] for a caption,
     * which an empty text removes; a text message needs a text. Where its media can be replaced, [replace] is the
     * picker the bar's "Replace" button opens.
     */
    data class Edit(
        override val messageId: Long,
        override val preview: UiText,
        val canBeEmpty: Boolean,
        val replace: ReplaceMedia? = null,
    ) : ComposerBar {
        override fun toString() = "Edit(messageId=$messageId, canBeEmpty=$canBeEmpty, replace=$replace, …)"
    }
}

/**
 * The composer of [chat], from the current user's [writeAccess] to it: its [user] for a private or secret chat, its
 * [basicGroup] or [supergroup] for a group or channel (null while unknown, or for other chats). A secret chat also
 * needs its [secretChat] ready (`REQUIREMENTS.md` FR-E1): while it waits for the other user, and once it ended, a
 * label says why there is no composer; nothing shows while TDLib has not announced it. A public group or channel the
 * user left or never joined offers "Join" instead ([ComposerUiState.Join]).
 */
internal fun composerState(
    chat: Chat,
    user: User?,
    basicGroup: BasicGroup?,
    supergroup: Supergroup?,
    secretChat: SecretChat? = null,
): ComposerUiState =
    if (chat.type is ChatType.Secret && secretChat?.state != SecretChatState.Ready) {
        secretComposerState(secretChat?.state)
    } else if (supergroup != null && supergroup.canJoin()) {
        val isChannel = (chat.type as? ChatType.Supergroup)?.isChannel == true
        ComposerUiState.Join(isChannel = isChannel, requestsToJoin = supergroup.joinByRequest && !isChannel)
    } else {
        when (chat.writeAccess(user, basicGroup, supergroup)) {
            WriteAccess.Allowed -> {
                supergroup?.paidComposerState()
                    ?: ComposerUiState.Available(
                        canSchedule = chat.type !is ChatType.Secret,
                        // A subscriber suggests posts in a channel's direct messages; its administrators answer them.
                        canSuggestPost =
                            supergroup?.isDirectMessages == true && !supergroup.isAdministeredDirectMessages,
                    )
            }

            WriteAccess.ReadOnly, WriteAccess.Unknown -> {
                ComposerUiState.Hidden
            }

            WriteAccess.NotMember -> {
                ComposerUiState.Unavailable(UiText.resource(R.string.composer_not_member))
            }

            WriteAccess.Restricted -> {
                ComposerUiState.Unavailable(UiText.resource(R.string.composer_restricted))
            }
        }
    }

/**
 * A channel's direct messages chat where each message costs Telegram Stars, for a subscriber: a label with the price
 * and that Pingogram can't pay yet (`CLAUDE.md` rule 3: shown honestly, never worked around); null where messages are
 * free, or for the channel's administrators, who never pay.
 */
private fun Supergroup.paidComposerState(): ComposerUiState? {
    val stars = paidMessageStarCount.takeIf { isDirectMessages && !isAdministeredDirectMessages && it > 0 }
    return stars?.let {
        val count = it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        ComposerUiState.Unavailable(UiText.plural(R.plurals.composer_channel_charges, count, count))
    }
}

/** The label of a secret chat that is not ready: pending or ended; nothing while it is not known. */
private fun secretComposerState(state: SecretChatState?): ComposerUiState =
    when (state) {
        SecretChatState.Pending -> ComposerUiState.Unavailable(UiText.resource(R.string.composer_secret_pending))
        SecretChatState.Closed -> ComposerUiState.Unavailable(UiText.resource(R.string.composer_secret_closed))
        SecretChatState.Ready, null -> ComposerUiState.Hidden
    }

/**
 * Whether the user can join this supergroup or channel from its conversation: it is public (a username anyone can
 * find), and they left it or never joined; not if they were removed, nor a private one, which only an invite link
 * opens.
 */
private fun Supergroup.canJoin(): Boolean = status == ChatMemberStatus.Left && usernames.isNotEmpty()
