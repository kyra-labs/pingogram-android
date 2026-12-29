package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.data.attachment.UploadCleaner
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.updates.updateRouter
import dev.kyralabs.pingogram.core.data.updates.updatesOf
import dev.kyralabs.pingogram.core.domain.model.MessageIdChange
import dev.kyralabs.pingogram.core.domain.repository.OutgoingMediaRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/**
 * [OutgoingMediaRepository] on TDLib's updates and [UploadCleaner], which deletes this device's copies of sent files.
 *
 * Most requests, `getMessageProperties` among them, do not know a sent message by its temporary id any more, hence
 * [changedIds]; `deleteMessages` and `forwardMessages` still do, for an hour.
 */
@AccountScoped
class TdlibOutgoingMediaRepository
    @Inject
    constructor(
        private val client: TdlibClient,
        @ApplicationScope private val scope: CoroutineScope,
        private val uploads: UploadCleaner,
    ) : OutgoingMediaRepository {
        override fun changedIds(chatId: Long): Flow<MessageIdChange> {
            val router = client.updateRouter(scope)
            // Both name the message by its new id, and the temporary one as the old (td_api.tl).
            val sent = router.updatesOf<TdApi.UpdateMessageSendSucceeded>().map { it.message to it.oldMessageId }
            val failed = router.updatesOf<TdApi.UpdateMessageSendFailed>().map { it.message to it.oldMessageId }
            return merge(sent, failed)
                .filter { (message, _) -> message.chatId == chatId }
                .map { (message, oldId) -> MessageIdChange(oldId, message.id) }
        }

        override fun hold(paths: Collection<String>) = uploads.hold(paths)

        override fun release(paths: Collection<String>) = uploads.release(paths)
    }
