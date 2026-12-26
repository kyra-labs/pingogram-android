package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.Message
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList

/** The window ends with the chat's newest message while its load still waits for the server. */
internal val HistoryWindow.isPreview get() = loadId != null && reachedEnd && messages.isNotEmpty()

/** The [newest] messages on the device, while the load waits and nothing is loaded; its page then replaces them. */
internal fun HistoryWindow.previewing(newest: List<Message>): HistoryWindow {
    if (loadId == null || messages.isNotEmpty() || reachedStart) return this
    val messages = newest.sortedByDescending { it.id }.toPersistentList()
    // As for a page: a change can have come before its message was read. Each stays for the load's page.
    return changesWhileLoading.fold(
        copy(messages = messages, reachedEnd = true, changesWhileLoading = persistentListOf()),
        HistoryWindow::applying,
    )
}

/** The page of the load that waits no longer replaces the messages. */
internal fun HistoryWindow.keepingPreview(): HistoryWindow = if (isPreview) copy(keepsMessages = true) else this
