package dev.kyralabs.pingogram.feature.chat.ui.attach

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.feature.chat.ui.composer.CaptionHandoff
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Why Telegram refused what the attach menu sent from a conversation left by then ([ChatAttachments]), for the app
 * shell's snackbar ([UnsentAttachmentNotices]). Each is kept until a shell shows it, as nothing else says so. A
 * refused caption goes to the chat's composer where it is open again by then ([composerOf]).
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

        private val open = mutableListOf<Pair<Long, CaptionHandoff>>()

        /** [composer] writes in chat [chatId] until the result is closed; on the main thread. */
        internal fun follow(
            chatId: Long,
            composer: CaptionHandoff,
        ): AutoCloseable {
            val entry = chatId to composer
            open += entry
            return AutoCloseable { open -= entry }
        }

        /** The composer of chat [chatId], the one opened last; null while it is not open. On the main thread. */
        internal fun composerOf(chatId: Long): CaptionHandoff? = open.lastOrNull { it.first == chatId }?.second
    }
