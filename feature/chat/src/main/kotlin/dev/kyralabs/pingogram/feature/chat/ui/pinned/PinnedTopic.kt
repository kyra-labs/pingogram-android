package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.navigation.PinnedMessagesRoute

/** The forum topic or message thread a [PinnedMessagesRoute] names; null for the whole chat. */
internal val PinnedMessagesRoute.topic: MessageTopic?
    get() =
        topicId?.let(MessageTopic::Forum)
            ?: threadId?.let(MessageTopic::Thread)
            ?: savedTopicId?.let(MessageTopic::SavedMessages)
            ?: directTopicId?.let(MessageTopic::DirectMessages)

/** The page of the pinned messages of chat [chatId]'s conversation of this topic (the whole chat for none). */
internal fun MessageTopic?.pinnedMessagesRoute(chatId: Long): PinnedMessagesRoute =
    PinnedMessagesRoute(
        chatId = chatId,
        topicId = (this as? MessageTopic.Forum)?.topicId,
        threadId = (this as? MessageTopic.Thread)?.threadId,
        savedTopicId = (this as? MessageTopic.SavedMessages)?.topicId,
        directTopicId = (this as? MessageTopic.DirectMessages)?.topicId,
    )
