package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.repository.AttachmentRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupRepository
import dev.kyralabs.pingogram.core.domain.repository.LinkPreviewRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.core.domain.repository.SearchRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository

/**
 * What most parts of a conversation reach, which [ChatViewModel] hands to the holders of its parts beside their own
 * repositories: the users, chats, groups and search, and the history, texts sent and attachments ([messages] and
 * [attachments] the topic's in a topic's conversation).
 */
internal class ConversationRepositories(
    val users: UserRepository,
    val chats: ChatRepository,
    val search: SearchRepository,
    val groups: GroupRepository,
    val messages: MessageRepository,
    val attachments: AttachmentRepository,
    val linkPreviews: LinkPreviewRepository? = null,
)
