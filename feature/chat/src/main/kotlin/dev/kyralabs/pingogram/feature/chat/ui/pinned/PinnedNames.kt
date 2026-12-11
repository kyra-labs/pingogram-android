package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.domain.repository.SearchRepository
import dev.kyralabs.pingogram.core.ui.text.MentionTarget
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatMentions
import dev.kyralabs.pingogram.feature.chat.ui.ForwardSource
import dev.kyralabs.pingogram.feature.chat.ui.open
import kotlinx.coroutines.CoroutineScope

/**
 * Opens what a pinned message names, for [PinnedMessagesViewModel], as the conversation does: a sender's profile, a
 * chat, a mention ([ChatMentions], looked up in [scope]) and where a forward comes from ([open]); a forward from chat
 * [chatId] itself goes to its message through [jump]. What opens, or the snackbar instead, goes out through [onEffect].
 */
internal class PinnedNames(
    private val chatId: Long,
    search: SearchRepository,
    scope: CoroutineScope,
    private val jump: (messageId: Long) -> Unit,
    private val onEffect: (PinnedPageEffect) -> Unit,
) {
    private val mentions = ChatMentions(search, scope, ::send)

    fun openProfile(userId: Long) = onEffect(PinnedPageEffect.OpenProfile(userId))

    fun openChat(chatId: Long) = onEffect(PinnedPageEffect.OpenChat(chatId))

    fun openMention(target: MentionTarget) = mentions.open(target)

    fun openForwardSource(source: ForwardSource) = source.open(chatId, jump, ::send)

    /** Sends what the conversation's helpers open as the page's own effect. */
    private fun send(effect: ChatEffect) {
        val pinned =
            when (effect) {
                is ChatEffect.OpenProfile -> PinnedPageEffect.OpenProfile(effect.userId)
                is ChatEffect.OpenChat -> PinnedPageEffect.OpenChat(effect.chatId)
                is ChatEffect.OpenMessage -> PinnedPageEffect.OpenMessage(effect.chatId, effect.messageId)
                ChatEffect.ForwardSourceHidden -> PinnedPageEffect.ForwardSourceHidden
                is ChatEffect.ShowError -> PinnedPageEffect.ShowError(effect.error)
                else -> null
            }
        pinned?.let(onEffect)
    }
}
