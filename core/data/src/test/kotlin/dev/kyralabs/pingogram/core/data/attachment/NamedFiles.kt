package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import org.drinkless.tdlib.TdApi
import java.io.File

/**
 * The files TDLib calls downloaded, by message, as its source has it (`FileManager`, `MessagesManager::view_messages`):
 * an uploaded file keeps the path of its copy once the message is sent, and while TDLib runs it looks whether the file
 * is still there only when the message is viewed, then forgets a path that is gone.
 */
internal class NamedFiles(
    client: FakeTdlibClient,
) {
    private val paths = HashMap<Long, List<String>>()

    init {
        client.on(TdApi.ViewMessages::class) { view ->
            view.messageIds.forEach { id -> paths[id] = paths[id].orEmpty().filter { File(it).exists() } }
            TdResult.Success(TdApi.Ok())
        }
    }

    /** Message [messageId] was sent, or its file replaced, from the copies [files]. */
    fun uploaded(
        messageId: Long,
        vararg files: File,
    ) {
        paths[messageId] = files.map { it.path }
    }

    /** The messages whose file TDLib calls downloaded although it is gone. */
    fun missing(): Set<Long> = paths.filterValues { named -> named.any { !File(it).exists() } }.keys
}
