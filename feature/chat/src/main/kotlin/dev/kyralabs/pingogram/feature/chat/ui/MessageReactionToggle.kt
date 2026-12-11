package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.ReactionType
import dev.kyralabs.pingogram.core.domain.repository.MessageActionRepository

/**
 * Takes the user's reaction [type] off [message] of chat [chatId] if they chose it, else adds it, without asking first:
 * TDLib refuses a reaction it does not offer. The conversation and the pinned messages page share it.
 */
internal suspend fun MessageActionRepository.toggleReaction(
    chatId: Long,
    message: Message,
    type: ReactionType,
): Outcome<Unit> {
    val chosen =
        message.interactionInfo
            ?.reactions
            .orEmpty()
            .any { it.type == type && it.isChosen }
    return if (chosen) removeReaction(chatId, message.id, type) else addReaction(chatId, message.id, type)
}
