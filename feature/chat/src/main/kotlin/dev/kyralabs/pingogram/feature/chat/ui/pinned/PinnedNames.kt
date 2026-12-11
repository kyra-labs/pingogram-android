package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.MessageThreadRepository
import dev.kyralabs.pingogram.core.domain.repository.SearchRepository
import dev.kyralabs.pingogram.core.ui.text.MentionTarget
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatMentions
import dev.kyralabs.pingogram.feature.chat.ui.ForwardSource
import dev.kyralabs.pingogram.feature.chat.ui.open
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Opens what a pinned message names, for [PinnedMessagesViewModel], as the conversation does: a sender's profile, a
 * chat, a mention ([ChatMentions], looked up in [scope]), where a forward comes from ([open]) and its thread of
 * comments or replies ([threads]); a forward from chat [chatId] itself goes to its message through [jump]. What
 * opens, or the snackbar instead, goes out through [onEffect].
 */
internal class PinnedNames(
    private val chatId: Long,
    search: SearchRepository,
    private val threads: MessageThreadRepository,
    private val scope: CoroutineScope,
    private val jump: (messageId: Long) -> Unit,
    private val onEffect: (PinnedPageEffect) -> Unit,
) {
    private val mentions = ChatMentions(search, scope, ::send)

    fun openProfile(userId: Long) = onEffect(PinnedPageEffect.OpenProfile(userId))

    fun openChat(chatId: Long) = onEffect(PinnedPageEffect.OpenChat(chatId))

    fun openMention(target: MentionTarget) = mentions.open(target)

    fun openForwardSource(source: ForwardSource) = source.open(chatId, jump, ::send)

    /** Opens the thread of message [messageId]: its comments or replies; a snackbar if it has none (any more). */
    fun openThread(messageId: Long) {
        scope.launch {
            when (val found = threads.thread(chatId, messageId)) {
                is Outcome.Success -> onEffect(PinnedPageEffect.OpenThread(found.value.chatId, found.value.topic))
                is Outcome.Failure -> onEffect(PinnedPageEffect.ShowError(found.error))
            }
        }
    }

    private fun send(effect: ChatEffect) {
        effect.toPinnedEffect()?.let(onEffect)
    }
}
