package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.SharedMediaKind
import dev.kyralabs.pingogram.core.domain.model.SharedMediaPage
import dev.kyralabs.pingogram.core.domain.repository.SharedMediaRepository

/**
 * Finds a chat's voice messages and songs as TDLib's search would: by default in the histories [messages] holds,
 * unless a test sets [found]. Records each search in [searches].
 */
internal class FakeSharedMediaRepository(
    private val messages: FakeMessageRepository,
) : SharedMediaRepository {
    /** `<chatId>:<kind>:<messageId>:<newer|older>:<topic>`, in order. */
    val searches = mutableListOf<String>()

    /** What a search finds next to a message: its neighbour in the loaded history unless a test sets otherwise. */
    var found: (chatId: Long, kind: SharedMediaKind, messageId: Long, newer: Boolean) -> Message? =
        { chatId, kind, messageId, newer ->
            val ofKind =
                messages.histories.value[chatId]
                    ?.messages
                    .orEmpty()
                    .filter { it.isOf(kind) }
            if (newer) {
                ofKind.filter { it.id > messageId }.minByOrNull { it.id }
            } else {
                ofKind.filter { it.id < messageId }.maxByOrNull { it.id }
            }
        }

    override suspend fun page(
        chatId: Long,
        kind: SharedMediaKind,
        fromMessageId: Long,
        limit: Int,
    ): Outcome<SharedMediaPage> = throw UnsupportedOperationException("Not used by the conversation")

    override suspend fun nextTo(
        chatId: Long,
        kind: SharedMediaKind,
        messageId: Long,
        newer: Boolean,
        topic: MessageTopic?,
    ): Outcome<Message?> {
        searches += "$chatId:$kind:$messageId:${if (newer) "newer" else "older"}:$topic"
        return Outcome.Success(found(chatId, kind, messageId, newer))
    }
}

private fun Message.isOf(kind: SharedMediaKind): Boolean =
    when (kind) {
        SharedMediaKind.Voice -> content is MessageContent.VoiceNote
        SharedMediaKind.Music -> content is MessageContent.Audio
        else -> false
    }
