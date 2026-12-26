package dev.kyralabs.pingogram.core.data.usecase

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.core.domain.usecase.PrefetchChatHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlin.time.Duration

/**
 * [PrefetchChatHistory] on the active account's [MessageRepository.prefetchOpening], one chat or topic at a time: the
 * reading runs in the application's [scope], so it goes on after the tap stops waiting, for the conversation to join.
 * Each call asks for the active account's repository, as an account switch replaces it.
 */
@Singleton
class DefaultPrefetchChatHistory internal constructor(
    /** Reads the opening page of a chat, or of one of its topics, into the active account's window. */
    private val read: suspend (chatId: Long, topic: MessageTopic.Forum?) -> Outcome<Unit>,
    private val scope: CoroutineScope,
) : PrefetchChatHistory {
    @Inject
    internal constructor(
        messages: Provider<MessageRepository>,
        @ApplicationScope scope: CoroutineScope,
    ) : this(read = { chatId, topic -> messages.get().prefetchOpening(chatId, topic) }, scope = scope)

    /** The chat or topic being read and its reading; main thread only. */
    private var running: Reading? = null

    override suspend fun prefetch(
        chatId: Long,
        timeout: Duration,
    ): Boolean {
        val reading = reading(chatId, topic = null)
        // join, not await: a reading another tap or the chat list leaving stopped lets this tap go on, without it.
        withTimeoutOrNull(timeout) { reading.load.join() }
        return reading.load.isCompleted && !reading.load.isCancelled
    }

    override fun start(
        chatId: Long,
        topic: MessageTopic.Forum,
    ) {
        reading(chatId, topic)
    }

    override fun cancel() {
        running?.load?.cancel()
        running = null
    }

    /** The reading under way of this chat or topic, else a new one in place of any other. */
    private fun reading(
        chatId: Long,
        topic: MessageTopic.Forum?,
    ): Reading {
        running?.takeIf { it.chatId == chatId && it.topic == topic && it.load.isActive }?.let { return it }
        cancel()
        return Reading(chatId, topic, scope.async { read(chatId, topic) }).also { running = it }
    }

    private class Reading(
        val chatId: Long,
        val topic: MessageTopic.Forum?,
        val load: Deferred<Outcome<Unit>>,
    )
}
