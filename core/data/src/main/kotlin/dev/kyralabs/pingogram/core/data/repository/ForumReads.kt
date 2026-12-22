package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.drinkless.tdlib.TdApi
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Tells TDLib that a forum is read once the person has read all its topics. Reading a topic lowers the topic's count
 * alone (`MessagesManager::view_messages`), so the forum's own, which the chat list, the folder tabs, the widgets and
 * the notifications take, would stay for good.
 *
 * It sends what "Mark as read" in the chat list does, `viewMessages` with `force_read`, up to the newest message of
 * the read topics: one that comes meanwhile stays unread. At most one at a time, and once for each newest message,
 * whether the count follows or not; not before Telegram's `FLOOD_WAIT` is over, nor retried by itself then.
 */
@AccountScoped
class ForumReads internal constructor(
    private val client: TdlibClient,
    private val chats: ChatRepository,
    private val scope: CoroutineScope,
    private val timeSource: TimeSource,
) {
    @Inject
    constructor(
        client: TdlibClient,
        chats: ChatRepository,
        @ApplicationScope scope: CoroutineScope,
    ) : this(client, chats, scope, TimeSource.Monotonic)

    private val lock = Mutex()

    /** Up to which message each forum was told read, by chat id; guarded by [lock], as [floodWait] is. */
    private val told = HashMap<Long, Long>()
    private var floodWait: TimeMark? = null

    /**
     * For as long as it is collected, which is while forum [chatId] is open: tells TDLib each time all its topics are
     * read ([readUpTo], their newest message; null while they are not, or not all known) and the forum still counts
     * unread messages. Not while the person has marked it as unread, which `force_read` would undo.
     */
    suspend fun follow(
        chatId: Long,
        readUpTo: Flow<Long?>,
    ) {
        combine(readUpTo, chats.chat(chatId)) { messageId, chat ->
            // The marks are in it to look again once they change.
            chat
                ?.takeIf { it.unreadCount > 0 && !it.isMarkedAsUnread }
                ?.let { Triple(messageId, it.unreadMentionCount, it.unreadReactionCount) }
        }.distinctUntilChanged()
            .collectLatest { left ->
                val messageId = left?.first ?: return@collectLatest
                // In the app's scope: its answer counts even if the forum is closed meanwhile.
                if (holdsNoMark(chatId, messageId)) scope.launch { tell(chatId, messageId) }
            }
    }

    /** Message [messageId] has no unread mention, reaction or poll vote, which viewing it would remove (offline). */
    private suspend fun holdsNoMark(
        chatId: Long,
        messageId: Long,
    ): Boolean {
        val message = client.request(TdApi.GetMessageLocally(chatId, messageId)).getOrNull() ?: return false
        return !message.containsUnreadMention && !message.containsUnreadPollVotes &&
            message.unreadReactions.isNullOrEmpty()
    }

    private suspend fun tell(
        chatId: Long,
        messageId: Long,
    ) = lock.withLock {
        if (messageId <= (told[chatId] ?: 0) || floodWait?.hasNotPassedNow() == true) return@withLock
        told[chatId] = messageId
        val request = TdApi.ViewMessages(chatId, longArrayOf(messageId), TdApi.MessageSourceChatList(), true)
        val error = (client.request(request) as? Outcome.Failure)?.error
        if (error is DomainError.FloodWait) {
            told.remove(chatId)
            floodWait = timeSource.markNow() + error.seconds.seconds
        }
    }
}
