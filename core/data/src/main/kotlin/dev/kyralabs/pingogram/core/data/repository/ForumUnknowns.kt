package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.ForumTopic
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import org.drinkless.tdlib.TdApi

/**
 * What a forum's loaded topics may not show of its messages, so that [readUpTo] never takes a message for read that
 * the app was not told of.
 */
internal data class ForumUnknowns(
    /** How many topics the last page counts that no page listed. */
    val missing: Int = 0,
    /**
     * The newest incoming message that came since in each topic, by topic id, loaded or not. 0 for an own one in a
     * topic that is not loaded: it moves the topic to the top, so the pages to come leave it out.
     */
    val arrived: PersistentMap<Int, Long> = persistentMapOf(),
    /**
     * The newest message known when TDLib took the chat's last message away. It does so before it skips the messages of
     * a long time offline, which no update tells (`MessagesManager::on_get_channel_dialog`); null once it names one no
     * newer instead, as after a deletion.
     */
    val gapAfter: Long? = null,
)

/**
 * The newest message of the forum's topics once all are read; null while one has unread messages, or could have some:
 * until every page is loaded, General is there, and each message that came since is read.
 */
internal fun ForumState.readUpTo(): Long? {
    val isWhole = next == PageOffsets.END && unknowns.missing == 0 && unknowns.gapAfter == null
    val isRead =
        isWhole && topics.values.any { it.isGeneral } && topics.values.none { it.unreadCount > 0 } &&
            unknowns.arrived.all { (topicId, id) -> topics[topicId]?.isReadUpTo(id) == true }
    return if (isRead) newestInTopics() else null
}

private fun ForumTopic.isReadUpTo(messageId: Long) = lastReadInboxMessageId >= messageId

/** An own message still being sent has no id for good: its topic counts up to where it is read. */
private fun ForumState.newestInTopics(): Long =
    topics.values.maxOfOrNull { topic ->
        topic.lastMessage?.takeIf { it.sendingState == null }?.id ?: topic.lastReadInboxMessageId
    } ?: 0

/** The cache with what [update] says about messages its forum's topics may not show ([ForumUnknowns]). */
internal fun TopicCache.watching(update: TdApi.Update): TopicCache {
    val chatId =
        when (update) {
            is TdApi.UpdateNewMessage -> update.message.chatId
            is TdApi.UpdateDeleteMessages -> update.chatId
            is TdApi.UpdateChatLastMessage -> update.chatId
            else -> null
        }
    val forum = chatId?.let(forums::get) ?: return this
    val unknowns = forum.unknownsAfter(update)
    return if (unknowns == forum.unknowns) {
        this
    } else {
        copy(forums = forums.putting(chatId, forum.copy(unknowns = unknowns)))
    }
}

private fun ForumState.unknownsAfter(update: TdApi.Update): ForumUnknowns =
    when (update) {
        is TdApi.UpdateNewMessage -> {
            // A message without a topic is General's, as its history shows it.
            val topicId = update.message.forumTopicId() ?: MessageTopic.GENERAL_TOPIC_ID
            if (update.message.schedulingState == null) unknownsAfter(update.message, topicId) else unknowns
        }

        is TdApi.UpdateDeleteMessages -> {
            // Nothing is left to read of what came in a loaded topic; one not loaded stays missing.
            val gone = unknowns.arrived.filter { (topicId, id) -> id in update.messageIds && topicId in topics }.keys
            if (update.isPermanent) unknowns.without(gone) else unknowns
        }

        is TdApi.UpdateChatLastMessage -> {
            // Before the first page there is nothing a gap could hide: the pages to come are newer.
            if (next == null) unknowns else unknowns.copy(gapAfter = gapAfter(update.lastMessage?.id))
        }

        else -> {
            unknowns
        }
    }

private fun ForumState.unknownsAfter(
    message: TdApi.Message,
    topicId: Int,
): ForumUnknowns =
    when {
        !message.isOutgoing -> unknowns.copy(arrived = unknowns.arrived.putting(topicId, message.id))
        topicId in topics || topicId in unknowns.arrived -> unknowns
        else -> unknowns.copy(arrived = unknowns.arrived.putting(topicId, 0))
    }

private fun ForumUnknowns.without(topicIds: Set<Int>) =
    copy(arrived = topicIds.fold(arrived) { left, topicId -> left.removing(topicId) })

/** [ForumUnknowns.gapAfter] once TDLib names [messageId] as the chat's last message, or none. */
private fun ForumState.gapAfter(messageId: Long?): Long? {
    val gap = unknowns.gapAfter
    return when {
        messageId == null -> gap ?: maxOf(newestInTopics(), unknowns.arrived.values.maxOrNull() ?: 0)
        gap != null && messageId <= gap -> null
        else -> gap
    }
}
