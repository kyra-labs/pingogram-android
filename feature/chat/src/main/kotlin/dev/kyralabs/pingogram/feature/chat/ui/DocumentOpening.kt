package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.Document
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.isViewableImage
import dev.kyralabs.pingogram.core.domain.model.shapeThumbnail
import dev.kyralabs.pingogram.core.domain.repository.PictureFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Where a tapped document that is on the device opens: a picture sent as a file in the app's media viewer, anything
 * else in another app. A picture with a thumbnail is one by its type; one without is read first ([PictureFiles], in
 * [scope]), so a damaged file still goes to another app. One read at a time: a tap during it opens nothing.
 */
internal class DocumentOpening(
    private val pictures: PictureFiles,
    private val scope: CoroutineScope,
) {
    private var reading: Job? = null

    /** Opens [document], whose file is at [path], by [inViewer] or [elsewhere]. */
    fun open(
        document: Document,
        path: String,
        inViewer: () -> Unit,
        elsewhere: () -> Unit,
    ) {
        // During a read no tap opens anything, on another document either: the read opens its own in a moment.
        if (reading?.isActive == true) return
        when {
            !document.isViewableImage -> elsewhere()
            document.shapeThumbnail != null -> inViewer()
            else -> reading = scope.launch { if (pictures.isPicture(path)) inViewer() else elsewhere() }
        }
    }

    /** The screen is out of sight: a read under way opens nothing. */
    fun stop() {
        reading?.cancel()
    }
}

/**
 * Sends the effect that opens the document of the message among these that [event] names, its file downloaded: a
 * picture sent as a file in the app's own viewer, another in another app ([DocumentOpening]). Nothing for other
 * messages and for files not on the device. Documents of chats that protect their content open too: Telegram lets
 * them be viewed, only not saved (`has_protected_content`), and Pingogram offers no saving here.
 */
internal fun List<ChatItem>.openFile(
    event: ChatEvent.OpenFile,
    transfers: ChatTransfers,
    opening: DocumentOpening,
    send: (ChatEffect) -> Unit,
) {
    val bubble = firstOrNull { it is ChatItem.Bubble && it.id == event.messageId } as? ChatItem.Bubble
    val document = (bubble?.content as? MessageContent.Document)?.document?.takeIf { it.file.id == event.fileId }
    val path = (transfers.fileStates.value[event.fileId] as? FileState.Downloaded)?.path
    if (document == null || path == null) return
    opening.open(
        document,
        path,
        inViewer = { send(ChatEffect.OpenMedia(event.messageId)) },
        elsewhere = { send(ChatEffect.OpenFile(path, document.mimeType.ifBlank { null })) },
    )
}
