package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.IO
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.repository.TdlibUpdateCache
import dev.kyralabs.pingogram.core.data.updates.updateRouter
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import java.io.File
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/**
 * Deletes the copies of sent files (`UploadFiles`) once TDLib no longer needs them, so the cache does not fill up
 * (`REQUIREMENTS.md` FR-C5). It follows TDLib's updates from before TDLib starts (`UpdateCacheModule`), and remembers
 * which message being sent uploads which copies:
 *
 * - `updateNewMessage` of an outgoing message being sent whose files are copies starts following it: a new message,
 *   or one sent again (`resendMessages` deletes the failed message, then adds a new one with the same files).
 * - `updateMessageSendSucceeded`: Telegram has the files, so the copies go, the message's own and those the update
 *   names (after a restart nothing is remembered, but TDLib keeps the local paths of the files it uploaded). TDLib
 *   then looks for the files of each message sent from them ([SentCopies]), as it calls them downloaded until it does.
 * - `updateMessageSendFailed`: the copies go, unless the message can be sent again; then its new id is followed.
 * - `updateDeleteMessages` (an upload cancelled, a message deleted): the copies go after [DELETE_GRACE], unless a
 *   message sent again took them over meanwhile, which TDLib announces right after deleting the failed one.
 * - TDLib closing (logout): the copies of every message followed go; their messages are gone with the database.
 * - At start, copies and camera files older than [maxAge] go: what a crash or a closed preview left behind, or a
 *   message TDLib still had to send after a restart and that nothing else reported.
 * - Copies [hold] keeps (a share sending the same copies to several chats, one after the other; the media viewer
 *   showing one) stay while held, even once a message uploaded them; [release] lets them go [DELETE_GRACE] later,
 *   unless a message still uploads them.
 *
 * Copies are known by the upload directory they were prepared in ([UploadFiles.uploadOf]), never by their paths: a
 * directory is deleted whole, so it stays while any file in it is needed, and TDLib names a copy by its real path,
 * which is not the app's own for the same file on Android up to 10.
 *
 * Updates are queued as they come and handled one at a time, in TDLib's order, on [io], where all file work runs.
 */
@AccountScoped
class UploadCleaner internal constructor(
    client: TdlibClient,
    private val files: UploadFiles,
    private val io: CoroutineDispatcher,
    private val scope: CoroutineScope,
    maxAge: Duration?,
) : TdlibUpdateCache {
    @Inject
    constructor(
        client: TdlibClient,
        files: UploadFiles,
        @Dispatcher(IO) io: CoroutineDispatcher,
        @ApplicationScope scope: CoroutineScope,
    ) : this(client, files, io, scope, MAX_AGE)

    /** The uploads of each message being sent (or failed, to be sent again), by id; touched on the queue only. */
    private val following = HashMap<Long, Set<File>>()

    /** How many held files each upload has ([hold]), one held twice counting twice; touched on the queue only. */
    private val held = HashMap<File, Int>()

    /** The sent messages TDLib still names each upload's copies in; touched on the queue only. */
    private val sentCopies = SentCopies(client, scope)

    private val queue = Channel<Event>(Channel.UNLIMITED)

    init {
        // Subscribed before the constructor returns, as UpdateStore does, so no update after it is missed.
        client.updateRouter(scope).onUpdates(UPLOAD_UPDATES) { update ->
            if (update.concernsUploads()) queue.trySend(Event.Update(update))
        }
        scope.launch(io) {
            maxAge?.let { files.deleteOlderThan(it.inWholeMilliseconds) }
            for (event in queue) handle(event)
        }
    }

    /**
     * Keeps the copies at [paths] until [release]: none of them is deleted meanwhile, whatever happens to the messages
     * that upload them. Files that are no copies are left alone. Takes effect before any update TDLib sends after this
     * call.
     */
    fun hold(paths: Collection<String>) {
        if (paths.isNotEmpty()) queue.trySend(Event.Hold(paths.toList()))
    }

    /**
     * Ends a [hold] of [paths], which may have been held in several calls: after [DELETE_GRACE] (so that the messages
     * sent while they were held are followed by then), the copies no message uploads and no other hold keeps are
     * deleted. Returns at once.
     */
    fun release(paths: Collection<String>) {
        if (paths.isEmpty()) return
        val released = paths.toList()
        scope.launch(io) {
            delay(DELETE_GRACE)
            queue.trySend(Event.Release(released))
        }
    }

    private fun handle(event: Event) {
        when (event) {
            is Event.GraceOver -> {
                delete(event.uploads)
            }

            is Event.Update -> {
                handle(event.update)
            }

            is Event.Hold -> {
                event.paths.mapNotNull(files::uploadOf).forEach { held[it] = (held[it] ?: 0) + 1 }
            }

            is Event.Release -> {
                val uploads = event.paths.mapNotNull(files::uploadOf)
                uploads.forEach { upload ->
                    val count = (held[upload] ?: 0) - 1
                    if (count > 0) held[upload] = count else held.remove(upload)
                }
                delete(uploads.toSet())
            }
        }
    }

    private fun handle(update: TdApi.Update) {
        when (update) {
            is TdApi.UpdateNewMessage -> follow(update.message.id, files.uploadsOf(update.message.content))
            is TdApi.UpdateMessageSendSucceeded -> sent(update)
            is TdApi.UpdateMessageSendFailed -> failed(update)
            is TdApi.UpdateDeleteMessages -> deleted(update.messageIds)
            is TdApi.UpdateAuthorizationState -> closed()
            else -> Unit
        }
    }

    private fun follow(
        messageId: Long,
        uploads: Set<File>,
    ) {
        if (uploads.isNotEmpty()) following[messageId] = uploads
    }

    private fun sent(update: TdApi.UpdateMessageSendSucceeded) {
        val uploads = following.remove(update.oldMessageId).orEmpty() + files.uploadsOf(update.message.content)
        sentCopies.add(update.message.chatId, update.message.id, uploads)
        delete(uploads)
    }

    private fun failed(update: TdApi.UpdateMessageSendFailed) {
        val uploads = following.remove(update.oldMessageId).orEmpty() + files.uploadsOf(update.message.content)
        val canRetry = (update.message.sendingState as? TdApi.MessageSendingStateFailed)?.canRetry == true
        if (canRetry) follow(update.message.id, uploads) else delete(uploads)
    }

    private fun deleted(messageIds: LongArray) {
        val orphans = messageIds.flatMapTo(HashSet()) { following.remove(it).orEmpty() }
        if (orphans.isEmpty()) return
        scope.launch(io) {
            delay(DELETE_GRACE)
            queue.trySend(Event.GraceOver(orphans))
        }
    }

    private fun closed() {
        val all = following.values.flatten().toSet()
        following.clear()
        sentCopies.clear()
        delete(all)
    }

    /** Deletes those of [uploads] that no message being followed uploads from and no hold keeps. */
    private fun delete(uploads: Set<File>) {
        if (uploads.isEmpty()) return
        val unused = uploads - following.values.flatten().toSet() - held.keys
        files.deleteUploads(unused.map { it.path })
        sentCopies.deleted(unused)
    }

    /** What the queue holds: an update, the end of a deleted message's grace, or a hold taken or ended. */
    private sealed interface Event {
        class Hold(
            val paths: List<String>,
        ) : Event

        class Release(
            val paths: List<String>,
        ) : Event

        class Update(
            val update: TdApi.Update,
        ) : Event

        class GraceOver(
            val uploads: Set<File>,
        ) : Event
    }

    internal companion object {
        /**
         * How long a deleted message's copies wait for a message sent again that takes them over, and released copies
         * for the messages sent while held.
         */
        val DELETE_GRACE: Duration = 5.seconds

        /** How old leftover copies and camera files are deleted at start. */
        val MAX_AGE: Duration = 7.days
    }
}

/** The updates [concernsUploads] looks at. */
private val UPLOAD_UPDATES =
    setOf(
        TdApi.UpdateAuthorizationState::class,
        TdApi.UpdateDeleteMessages::class,
        TdApi.UpdateMessageSendFailed::class,
        TdApi.UpdateMessageSendSucceeded::class,
        TdApi.UpdateNewMessage::class,
    )

/**
 * Whether [this] can concern a copy, checked quickly on TDLib's update stream: a file message being sent, the end of
 * a send, a deletion for good, TDLib closing.
 */
private fun TdApi.Update.concernsUploads(): Boolean =
    when (this) {
        is TdApi.UpdateNewMessage -> {
            message.isOutgoing &&
                message.sendingState is TdApi.MessageSendingStatePending &&
                message.content.localPaths().isNotEmpty()
        }

        is TdApi.UpdateMessageSendSucceeded, is TdApi.UpdateMessageSendFailed -> {
            true
        }

        is TdApi.UpdateDeleteMessages -> {
            isPermanent
        }

        is TdApi.UpdateAuthorizationState -> {
            authorizationState is TdApi.AuthorizationStateClosed
        }

        else -> {
            false
        }
    }

/** The uploads that the files of [content] are copies of. */
private fun UploadFiles.uploadsOf(content: TdApi.MessageContent): Set<File> =
    content.localPaths().mapNotNullTo(HashSet(), ::uploadOf)

/**
 * The local paths of the files of a photo, video, GIF, document, sticker, voice or video message (with their
 * thumbnails): those of a message being sent are the files it uploads. Empty for other content.
 */
internal fun TdApi.MessageContent.localPaths(): List<String> {
    val files =
        when (this) {
            is TdApi.MessagePhoto -> photo.sizes.map { it.photo }
            is TdApi.MessageVideo -> listOfNotNull(video.video, video.thumbnail?.file)
            is TdApi.MessageDocument -> listOfNotNull(document.document, document.thumbnail?.file)
            is TdApi.MessageAnimation -> listOfNotNull(animation.animation, animation.thumbnail?.file)
            is TdApi.MessageSticker -> listOfNotNull(sticker.sticker, sticker.thumbnail?.file)
            is TdApi.MessageVoiceNote -> listOf(voiceNote.voice)
            is TdApi.MessageVideoNote -> listOfNotNull(videoNote.video, videoNote.thumbnail?.file)
            else -> emptyList()
        }
    return files.mapNotNull { file -> file.local?.path?.takeIf { it.isNotEmpty() } }
}
