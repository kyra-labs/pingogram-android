package dev.kyralabs.pingogram.feature.chat.ui.attach

import dev.kyralabs.pingogram.core.common.result.DomainError
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Why Telegram refused what the attach menu sent from a conversation left by then ([ChatAttachments]), for the app
 * shell's snackbar ([UnsentAttachmentNotices]). Each is kept until a shell shows it, as nothing else says so.
 */
@Singleton
class UnsentAttachments
    @Inject
    constructor() {
        private val channel = Channel<DomainError>(Channel.UNLIMITED)

        /** The refusals, in order, each for one collector. */
        internal val errors: Flow<DomainError> = channel.receiveAsFlow()

        /** Hands [error] to the shell; from any thread. */
        internal fun add(error: DomainError) {
            channel.trySend(error)
        }
    }
