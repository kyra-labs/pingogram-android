package dev.kyralabs.pingogram.feature.media.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.AutoDownloadRules
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The downloads of the viewer's full files (`docs/PERFORMANCE.md` §3), for [MediaViewerViewModel], through
 * [FileRepository] in [scope]:
 *
 * - the shown item's at [DownloadPriority.Visible], whatever the network: the user opened it. Its neighbours' at
 *   [DownloadPriority.Prefetch], so turning the page shows the next one at once, but only those the automatic
 *   download rules in effect allow ([PageFile.mayPrefetch], `docs/PERFORMANCE.md` §7): on mobile data a photo by
 *   default, never a video nobody asked for. A neighbour that becomes the shown item moves up, and back down when
 *   it is a neighbour again;
 * - a neighbour's unfinished download that the rules no longer allow (the network changed) is cancelled;
 * - downloads it asked for of items more than [KEEP_DISTANCE] pages away are cancelled (what was downloaded stays,
 *   and the download continues from there), and so are the unfinished ones when the viewer closes ([cancelAll]); but
 *   never the file of an item that was shown: its bubble in the conversation may be waiting for the same file (a photo
 *   whose bubble shows its largest size), and TDLib finishes it for the bubble
 *   (`docs/audit/performance-review-2026-11.md`, M6);
 * - a file is asked for once per priority, once its state is known, and not at all once it is on the device;
 * - a video that streams as it plays ([focus]'s `streamed`) is left to its stream, which downloads from where it plays
 *   (`docs/adr/0028-streaming-media.md`): two downloads of one file would move each other's offset.
 *
 * A refused download of the shown item goes to [onError]; a neighbour's would only repeat it. Main thread only.
 */
internal class MediaDownloads(
    private val files: FileRepository,
    private val scope: CoroutineScope,
    private val onError: (DomainError) -> Unit,
) {
    /** The files asked for, by id, at the priority they were last asked for at. */
    private val requested = mutableMapOf<Int, DownloadPriority>()

    /** The files of the items shown so far: never cancelled, as their bubbles may wait for them. */
    private val shown = mutableSetOf<Int>()

    /**
     * Downloads around the item at [currentIndex] of [pages] (each item's full file, in pager order), whose known
     * states are [states], and cancels what is out of reach or no longer allowed; the shown item's file [streamed]
     * (if not null) is its stream's to download, and a live photo's [motion] downloads after its photo, while it is
     * shown.
     */
    fun focus(
        pages: List<PageFile>,
        currentIndex: Int,
        states: Map<Int, FileState>,
        streamed: Int? = null,
        motion: Int? = null,
    ) {
        // Neither asked for again nor cancelled: the stream downloads it now.
        if (streamed != null) requested.remove(streamed)
        val fileIds = pages.map { it.id }
        val wanted =
            buildMap {
                fileIds.getOrNull(currentIndex)?.let { put(it, DownloadPriority.Visible) }
                for (neighbour in listOf(currentIndex - 1, currentIndex + 1)) {
                    val page = pages.getOrNull(neighbour)?.takeIf { it.mayPrefetch } ?: continue
                    putIfAbsent(page.id, DownloadPriority.Prefetch)
                }
                motion?.let { putIfAbsent(it, DownloadPriority.Prefetch) }
            }
        fileIds.getOrNull(currentIndex)?.let(shown::add)
        for ((fileId, priority) in wanted) {
            if (!needsAsking(fileId, priority, streamed, states)) continue
            ask(fileId, priority)
        }
        val inReach = (currentIndex - KEEP_DISTANCE..currentIndex + KEEP_DISTANCE).mapNotNull(fileIds::getOrNull)
        for (fileId in requested.keys - inReach.toSet() - setOfNotNull(motion)) cancel(fileId, scope)
        // Asked for as a neighbour while the rules allowed it; a save stays the user's.
        val denied = pages.filterNot { it.mayPrefetch }.map { it.id }.toSet() - wanted.keys
        for (fileId in denied) if (requested[fileId].isOurs) cancel(fileId, scope)
    }

    /** Asks once more for [fileId], the shown item's, after its download failed; not if it came since ([states]). */
    fun retry(
        fileId: Int,
        states: Map<Int, FileState>,
    ) {
        if (states[fileId].needsDownload) ask(fileId, DownloadPriority.Visible)
    }

    private fun ask(
        fileId: Int,
        priority: DownloadPriority,
    ) {
        requested[fileId] = priority
        scope.launch {
            files.download(fileId, priority).onFailure { if (priority == DownloadPriority.Visible) onError(it) }
        }
    }

    /**
     * Whether [fileId] is to be asked for at [priority]: not [streamed], not asked for at it already, missing from the
     * device ([states]), and not saved by the user ([requestForSave]), whose download stays theirs, at its priority.
     */
    private fun needsAsking(
        fileId: Int,
        priority: DownloadPriority,
        streamed: Int?,
        states: Map<Int, FileState>,
    ): Boolean {
        val asked = requested[fileId]
        return fileId != streamed && asked != priority && asked != DownloadPriority.Requested &&
            states[fileId].needsDownload
    }

    /**
     * The user saves the item of message [messageId] in chat [chatId], whose file [fileId] is not on the device yet
     * ([states]): its download becomes theirs, in the background, on the downloads list and in the transfers
     * notification ([FileRepository.downloadFromMessage], `REQUIREMENTS.md` "Downloads"). Once per file. Never
     * cancelled here: a save is of the shown item, whose file [cancel] leaves alone.
     */
    fun requestForSave(
        fileId: Int,
        chatId: Long,
        messageId: Long,
        states: Map<Int, FileState>,
    ) {
        if (requested[fileId] == DownloadPriority.Requested || !states[fileId].needsDownload) return
        requested[fileId] = DownloadPriority.Requested
        scope.launch { files.downloadFromMessage(fileId, chatId, messageId).onFailure(onError) }
    }

    /**
     * Cancels, in [scope], every download asked for that is not known to be complete by [states]: the viewer closes,
     * so its own scope is gone.
     */
    fun cancelAll(
        states: Map<Int, FileState>,
        scope: CoroutineScope,
    ) {
        for (fileId in requested.keys.toList()) {
            if (states[fileId] is FileState.Downloaded) requested.remove(fileId) else cancel(fileId, scope)
        }
    }

    private fun cancel(
        fileId: Int,
        scope: CoroutineScope,
    ) {
        requested.remove(fileId)
        if (fileId !in shown) scope.launch { files.cancelDownload(fileId) }
    }

    private companion object {
        /** How many pages away from the shown item downloads it asked for go on. */
        const val KEEP_DISTANCE = 2
    }
}

/**
 * An item's full file ([id]; 0 for an item without one) and whether it [mayPrefetch]: download while its item is
 * only a neighbour of the shown one.
 */
internal data class PageFile(
    val id: Int,
    val mayPrefetch: Boolean,
)

/**
 * Whether [media]'s full file downloads by itself under these rules, as its bubble's would: a photo if [photos], a
 * video or GIF if [videos] and within the size limit (a size TDLib does not know yet, 0, is within it).
 */
internal fun AutoDownloadRules.allows(media: ViewerMedia): Boolean =
    when (media) {
        is ViewerMedia.Image -> photos
        is ViewerMedia.Clip -> videos && media.video.file.size <= videoSizeLimit
        is ViewerMedia.Gif -> videos && media.animation.file.size <= videoSizeLimit
    }

/** [media]'s full file, which may download as a neighbour if these rules allow it; none for an item without media. */
internal fun AutoDownloadRules.pageFile(media: ViewerMedia?): PageFile =
    PageFile(media?.fileId ?: 0, mayPrefetch = media != null && allows(media))

/** Asked for by the viewer itself, not by a save. */
private val DownloadPriority?.isOurs: Boolean
    get() = this == DownloadPriority.Visible || this == DownloadPriority.Prefetch

/**
 * The file is known to be missing, in part or whole, and TDLib can download it. Not while TDLib has not reported it
 * yet: it reports every followed file at once, and it may be on the device already.
 */
private val FileState?.needsDownload: Boolean
    get() =
        when (this) {
            is FileState.NotDownloaded -> canBeDownloaded
            is FileState.Downloading -> true
            is FileState.Downloaded, null -> false
        }
