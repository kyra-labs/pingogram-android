package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.inTopic
import org.drinkless.tdlib.TdApi

/** The forum of the tests on reading one whole. */
internal const val FORUM = -100L
internal const val GENERAL = MessageTopic.GENERAL_TOPIC_ID

/** Topic [id] of [FORUM], its newest message [last] incoming, read up to there unless it has [unread] messages. */
internal fun topic(
    id: Int,
    last: Long?,
    unread: Int = 0,
    lastRead: Long = if (unread == 0) last ?: 0 else 0,
) = TdApi.ForumTopic().also {
    it.info = TdApi.ForumTopicInfo()
    it.info.chatId = FORUM
    it.info.forumTopicId = id
    it.info.name = "Topic $id"
    it.info.icon = TdApi.ForumTopicIcon(0x6FB9F0, 0)
    it.info.creatorId = TdApi.MessageSenderUser(1)
    it.info.isGeneral = id == GENERAL
    it.lastMessage = last?.let { message -> incoming(message, id) }
    it.unreadCount = unread
    it.lastReadInboxMessageId = lastRead
    it.notificationSettings = TdApi.ChatNotificationSettings()
}

/** Message [id] of [FORUM], from someone else, in topic [topicId]. */
internal fun incoming(
    id: Long,
    topicId: Int,
) = message(id = id, chatId = FORUM).inTopic(TdApi.MessageTopicForum(topicId))
