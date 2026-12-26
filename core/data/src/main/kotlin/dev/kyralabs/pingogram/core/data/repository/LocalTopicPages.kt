package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.data.mapper.toMessage
import dev.kyralabs.pingogram.core.data.repository.HistoryPage.Kind
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.ServiceAction
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import org.drinkless.tdlib.TdApi

/**
 * The pages of a forum topic that TDLib has on the device. It has no local answer for a topic's history, but one for
 * the whole forum's (`getChatHistory` with `only_local`), which holds the topic's messages among the others'.
 *
 * Such an answer never has gaps (`OrderedMessages::get_history` and the message database, TDLib 1.8.70): it holds
 * messages TDLib knows to follow each other and stops where it does not, and after a gap in what it received of a forum
 * it starts anew from the newest message. So several answers, each read from where the last one ended, are one part of
 * the forum's history ([ForumRun]), and the topic's messages in it are all the topic has there.
 *
 * Each page is null where the device does not hold about a screenful of the topic ([SCREENFUL]) around the place asked
 * for, or not all that is left of it there: the server's page then shows. A busy forum can hold many other messages
 * between two of a topic, so the reading stops as soon as it is not on its way to a screenful within [MOST_READ]
 * messages.
 *
 * The device can be behind what the app knows of a topic: after a night without the app, the topics come from the
 * server while TDLib still catches up with the forum's messages. A page therefore ends the topic only if it also
 * reaches the last message the app knows of it ([knownLastMessageId]; null if it knows none).
 */
internal class LocalTopicPages(
    private val client: TdlibClient,
    private val knownLastMessageId: (HistoryKey) -> Long?,
) {
    /** The topic's newest messages; null if the device is behind. */
    suspend fun newest(
        chatId: Long,
        topic: MessageTopic.Forum,
    ): HistoryPage? {
        val run = newestRun(chatId, topic) ?: return null
        return run.topic
            .takeIf(run::fills)
            ?.let { HistoryPage(it, Kind.Replacing, reachedStart = run.reachedTopicStart, reachedEnd = true) }
    }

    /**
     * The newest messages of topic or chat [key], however few; none if the device is behind, or TDLib has no local
     * answer for the history.
     */
    suspend fun newestOnDevice(key: HistoryKey): List<Message> {
        val topic = key.topic as? MessageTopic.Forum
        return if (key.topic == topic) newestRun(key.chatId, topic)?.topic.orEmpty() else emptyList()
    }

    /** The run that ends with the newest message, up to a screenful; null if the device is behind. */
    private suspend fun newestRun(
        chatId: Long,
        topic: MessageTopic.Forum?,
    ): ForumRun? {
        val run = ForumRun(chatId, topic)
        run.start(fromMessageId = 0, offset = 0)
        if (!run.reachedEnd) return null
        run.readOlder { run.topic.size >= SCREENFUL }
        return run
    }

    /** The topic's messages before [fromMessageId]. */
    suspend fun older(
        chatId: Long,
        topic: MessageTopic.Forum,
        fromMessageId: Long,
    ): HistoryPage? {
        val run = ForumRun(chatId, topic)
        run.start(fromMessageId, offset = 0)
        val older = { run.topic.filter { it.id < fromMessageId } }
        run.readOlder { older().size >= SCREENFUL }
        return older().takeIf(run::fills)?.let { HistoryPage(it, Kind.Older, reachedStart = run.reachedTopicStart) }
    }

    /** The topic's messages after [fromMessageId]. */
    suspend fun newer(
        chatId: Long,
        topic: MessageTopic.Forum,
        fromMessageId: Long,
    ): HistoryPage? {
        val run = ForumRun(chatId, topic)
        run.start(fromMessageId, offset = -READ_NEWER)
        if (!run.spans(fromMessageId)) return null
        val newer = { run.topic.filter { it.id > fromMessageId } }
        run.readNewer { newer().size >= SCREENFUL }
        val reachedEnd = run.reachedEnd
        return newer()
            .takeIf { it.size >= SCREENFUL || reachedEnd }
            ?.let { HistoryPage(it, Kind.Newer, reachedEnd = reachedEnd) }
    }

    /**
     * The topic's messages around [messageId]: a screenful after it, or all there are, and those before it that fill
     * the screen with them. It reads on for some to show above that place, but does without them.
     */
    suspend fun around(
        chatId: Long,
        topic: MessageTopic.Forum,
        messageId: Long,
    ): HistoryPage? {
        val run = ForumRun(chatId, topic)
        run.start(messageId, offset = -READ_NEWER)
        if (!run.spans(messageId)) return null
        val newer = { run.topic.count { it.id > messageId } }
        run.readNewer { newer() >= SCREENFUL }
        val hasNewer = newer() >= SCREENFUL || run.reachedEnd
        if (hasNewer) run.readOlder { run.topic.size >= SCREENFUL && run.topic.size - newer() >= SCREENFUL / 2 }
        return run.topic
            .takeIf { hasNewer && run.fills(it) }
            ?.let { HistoryPage(it, Kind.Replacing, run.reachedTopicStart, run.reachedEnd) }
    }

    /** A part of forum [chatId]'s history without gaps, read bit by bit, and what it holds of [ofTopic], or all. */
    private inner class ForumRun(
        private val chatId: Long,
        private val ofTopic: MessageTopic.Forum?,
    ) {
        /** The topic's messages in the run, newest first. */
        var topic: List<Message> = emptyList()
            private set

        private var newestId = 0L
        private var oldestId = 0L
        private var lastMessageId = Long.MAX_VALUE

        /** The answers read, and the forum's messages in them. */
        private var reads = 0
        private var size = 0

        /** The run reaches the forum's newest message, and the last one the app knows of the topic. */
        val reachedEnd get() = newestId >= lastMessageId

        /** The run holds the topic's first message, which says that it was created; General has none. */
        val reachedTopicStart: Boolean
            get() = (topic.lastOrNull()?.content as? MessageContent.Service)?.action is ServiceAction.ForumTopicCreated

        suspend fun start(
            fromMessageId: Long,
            offset: Int,
        ) {
            // From TDLib's memory. Before the messages: one that comes meanwhile joins the history by itself.
            val lastOfForum =
                client
                    .request(TdApi.GetChat(chatId))
                    .getOrNull()
                    ?.lastMessage
                    ?.id ?: Long.MAX_VALUE
            lastMessageId = maxOf(lastOfForum, knownLastMessageId(HistoryKey(chatId, ofTopic)) ?: 0)
            add(read(fromMessageId, offset))
        }

        /** The run holds message [messageId], or lies on both sides of where it was. */
        fun spans(messageId: Long): Boolean = newestId != 0L && messageId in oldestId..newestId

        /** [page] fills about a screen, or is all there is before the end of the run. */
        fun fills(page: List<Message>): Boolean = page.size >= SCREENFUL || reachedTopicStart

        suspend fun readOlder(isEnough: () -> Boolean) =
            readOn(isEnough) { read(oldestId, offset = 0).filter { it.id < oldestId } }

        suspend fun readNewer(isEnough: () -> Boolean) =
            readOn(isEnough) {
                if (reachedEnd) emptyList() else read(newestId, 1 - READ_SIZE).filter { it.id > newestId }
            }

        /** Reads on with [next] until [isEnough], the run ends, or it holds too little of the topic to get there. */
        private suspend fun readOn(
            isEnough: () -> Boolean,
            next: suspend () -> List<TdApi.Message>,
        ) {
            var more = newestId != 0L
            while (more && !isEnough() && isOnItsWay()) {
                val messages = next()
                add(messages)
                more = messages.isNotEmpty()
            }
        }

        /** TDLib's first answer often holds a single message, which tells nothing yet. */
        private fun isOnItsWay(): Boolean =
            reads < MOST_READS && (size < READ_SIZE / 2 || topic.size * MOST_READ >= SCREENFUL * size)

        private fun add(messages: List<TdApi.Message>) {
            if (messages.isEmpty()) return
            size += messages.size
            newestId = maxOf(newestId, messages.first().id)
            oldestId = if (oldestId == 0L) messages.last().id else minOf(oldestId, messages.last().id)
            // Those the topic's history holds (HistoryKey.holds), before mapping: a busy forum has many others.
            val found =
                messages.filter {
                    ofTopic == null || (it.forumTopicId() ?: MessageTopic.GENERAL_TOPIC_ID) == ofTopic.topicId
                }
            topic = (topic + found.map { it.toMessage() }).sortedByDescending { it.id }
        }

        private suspend fun read(
            fromMessageId: Long,
            offset: Int,
        ): List<TdApi.Message> {
            reads++
            return client
                .request(TdApi.GetChatHistory(chatId, fromMessageId, offset, READ_SIZE, true))
                .getOrNull()
                ?.messages
                .orEmpty()
                .filterNotNull()
        }
    }

    private companion object {
        /** Messages of the forum per read, as many as a chat's page has: a topic can be all that is written there. */
        const val READ_SIZE = 50

        /** How many of a read around a message are newer than it. */
        const val READ_NEWER = 30

        /** The most messages of the forum looked through for a page, and the most answers, which can hold few. */
        const val MOST_READ = 10 * READ_SIZE
        const val MOST_READS = 12
    }
}
