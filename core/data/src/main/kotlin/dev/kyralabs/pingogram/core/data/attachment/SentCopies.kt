package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

/**
 * Which sent messages TDLib still names each copy in, for [UploadCleaner]: TDLib goes on calling an uploaded file
 * downloaded at the path of its copy, so it has to look again once the copy is deleted ([lookForFilesOf]). Used from
 * the cleaner's queue only.
 */
internal class SentCopies(
    private val client: TdlibClient,
    private val scope: CoroutineScope,
) {
    private val messages = HashMap<String, Set<SentMessage>>()

    /** Message [messageId] of chat [chatId] was sent from the copies at [paths]. */
    fun add(
        chatId: Long,
        messageId: Long,
        paths: Collection<String>,
    ) {
        paths.forEach { path -> messages[path] = messages[path].orEmpty() + SentMessage(chatId, messageId) }
    }

    /** The copies at [paths] were deleted: TDLib looks for the files of every message sent from them, unwaited for. */
    fun deleted(paths: Collection<String>) {
        paths
            .flatMapTo(LinkedHashSet()) { messages.remove(it).orEmpty() }
            .groupBy({ it.chatId }, { it.messageId })
            .forEach { (chatId, messageIds) -> scope.launch { client.lookForFilesOf(chatId, messageIds) } }
    }

    /** TDLib closed: its messages are gone. */
    fun clear() = messages.clear()

    private data class SentMessage(
        val chatId: Long,
        val messageId: Long,
    )
}

/**
 * Has TDLib look for the files of messages [messageIds] of chat [chatId] on the disk, after their copies were deleted
 * (`docs/TDLIB.md`): it reports a file that is gone as not downloaded (`updateFile`), and it downloads like any other.
 * Without this it calls the file downloaded until the message is viewed the next time. `viewMessages` as from a
 * notification does only that: it reads nothing, counts no view and downloads nothing. A refusal changes nothing.
 */
internal suspend fun TdlibClient.lookForFilesOf(
    chatId: Long,
    messageIds: List<Long>,
) {
    send(TdApi.ViewMessages(chatId, messageIds.toLongArray(), TdApi.MessageSourceNotification(), false))
}
